"""State and Telegram actions for one TCQT group."""

import asyncio
import hmac
import html
import json
import logging
import re
import secrets
import sqlite3


def group_code(key: bytes, challenge: str) -> str:
    """HMAC over the original eight digits, including leading zeroes. See GroupCode.kt."""
    digest = hmac.digest(key, challenge.encode("ascii"), "sha256")
    offset = digest[-1] & 15
    value = int.from_bytes(digest[offset:offset + 4], "big") & 0x7fffffff
    return f"{value % 1_000_000:06d}"


class TelegramError(Exception):
    def __init__(self, message, code=0, delay=3):
        super().__init__(message)
        self.code = code
        self.delay = delay


PERMISSIONS = (
    "can_send_messages", "can_send_audios", "can_send_documents", "can_send_photos",
    "can_send_videos", "can_send_video_notes", "can_send_voice_notes", "can_send_polls",
    "can_send_other_messages", "can_add_web_page_previews", "can_react_to_messages",
    "can_edit_tag", "can_change_info", "can_invite_users", "can_pin_messages", "can_manage_topics",
)
PING_MENU = {"ping": "检查机器人响应"}
PRIVATE_MENU = {"start": "查看入群验证", "help": "查看可用命令"}
ADMIN_MENU = PRIVATE_MENU | PING_MENU
OWNER_MENU = ADMIN_MENU | {
    "status": "查看规则和待验证人数",
    "enable": "开启验证",
    "disable": "暂停新验证",
    "timeout 600": "验证时限（30–86400 秒）",
    "attempts 3": "尝试次数（1–10）",
    "cooldown 300": "冷静期（60–86400 秒，0 关闭）",
}
STAFF_MENUS = {"creator": OWNER_MENU, "administrator": ADMIN_MENU}
RULES = {"timeout": (30, 86400), "attempts": (1, 10), "cooldown": (60, 86400)}
PING = re.compile(r"/ping(?:@(\w+))?|@(\w+)\s+/ping", re.ASCII | re.IGNORECASE)
JOIN_SKEW = 15  # Look back only when no join notice or previous membership boundary is known.


def present(member):
    return member["status"] in ("member", "administrator", "creator") or member.get("is_member", False)


def mention(user):
    name = html.escape(user["first_name"])
    return f'<a href="tg://user?id={user["id"]}">{name}</a>'


def command_help(role):
    menu = STAFF_MENUS.get(role, PRIVATE_MENU)
    text = "\n".join(f"/{usage} {description}" for usage, description in menu.items())
    if role == "creator":
        text += "\n规则变更只影响后续入群的成员。"
    return text


class Gate:
    def __init__(self, db, api, chat, username, key):
        self.db = db
        self.api = api
        self.now = api.now
        self.chat = chat
        self.username = username
        self.key = key
        self.moderation = asyncio.Semaphore(4)
        self.notifications = asyncio.Semaphore(3)
        self.cleanup = asyncio.Event()
        self.migrated = set()
        self.polled_until = 0
        db.row_factory = sqlite3.Row
        db.executescript("""
            CREATE TABLE IF NOT EXISTS settings (
                chat INTEGER PRIMARY KEY, enabled INTEGER DEFAULT 1,
                timeout INTEGER DEFAULT 600, attempts INTEGER DEFAULT 3,
                cooldown INTEGER DEFAULT 300, next_update INTEGER DEFAULT 0
            );
            CREATE TABLE IF NOT EXISTS pending (
                uid INTEGER PRIMARY KEY, joined INTEGER, deadline INTEGER,
                remaining INTEGER, cooldown INTEGER, reminder INTEGER, prompt INTEGER, challenge TEXT
            );
            CREATE TABLE IF NOT EXISTS cooling (uid INTEGER PRIMARY KEY, expires INTEGER);
            CREATE TABLE IF NOT EXISTS inbox (
                seq INTEGER PRIMARY KEY, uid INTEGER, payload TEXT
            );
            CREATE INDEX IF NOT EXISTS inbox_member ON inbox(uid, seq);
            CREATE TABLE IF NOT EXISTS join_windows (
                uid INTEGER PRIMARY KEY, notice_mid INTEGER, started INTEGER, ends INTEGER
            );
            CREATE TABLE IF NOT EXISTS group_messages (
                mid INTEGER PRIMARY KEY, uid INTEGER, sent INTEGER, seq INTEGER, due INTEGER
            );
            CREATE INDEX IF NOT EXISTS by_sender ON group_messages(uid, seq);
            CREATE INDEX IF NOT EXISTS by_age ON group_messages(sent);
            CREATE INDEX IF NOT EXISTS to_delete ON group_messages(due) WHERE due IS NOT NULL;
            CREATE TABLE IF NOT EXISTS closed (
                uid INTEGER, joined INTEGER, ended INTEGER, last_seq INTEGER
            );
            CREATE INDEX IF NOT EXISTS closed_member ON closed(uid, ended);
        """)
        with db:
            if db.execute("SELECT 1 FROM settings WHERE chat != ?", (chat,)).fetchone():
                raise SystemExit("此数据库属于其他群，请为每个群使用独立的数据库")
            db.execute("INSERT OR IGNORE INTO settings(chat) VALUES (?)", (chat,))
            columns = {col["name"] for col in db.execute("PRAGMA table_info(pending)")}
            if "start_seq" not in columns:
                db.execute("ALTER TABLE pending ADD COLUMN start_seq INTEGER DEFAULT 0")
            if "challenge" not in columns:
                db.execute("ALTER TABLE pending ADD COLUMN challenge TEXT")
            if "mute_failed" not in columns:
                db.execute("ALTER TABLE pending ADD COLUMN mute_failed INTEGER DEFAULT 0")
            if not any(col["name"] == "can_close" for col in db.execute("PRAGMA table_info(inbox)")):
                db.execute("ALTER TABLE inbox ADD COLUMN can_close INTEGER DEFAULT 1")
            if not any(col["name"] == "opened_seq" for col in db.execute("PRAGMA table_info(join_windows)")):
                db.execute("ALTER TABLE join_windows ADD COLUMN opened_seq INTEGER DEFAULT 0")
            upgrade_windows = not any(col["name"] == "notice_mid" for col in db.execute("PRAGMA table_info(closed)"))
            if upgrade_windows:
                db.execute("ALTER TABLE closed ADD COLUMN notice_mid INTEGER")
                # Old early windows survived verification. Never reuse them for another join.
                db.execute("""
                    DELETE FROM join_windows WHERE EXISTS (
                        SELECT 1 FROM closed WHERE uid = join_windows.uid AND ended >= join_windows.started
                    )
                """)
            db.execute("""
                INSERT OR IGNORE INTO join_windows (uid, started, ends)
                SELECT uid, joined, deadline FROM pending
            """)
            if upgrade_windows:
                for row in db.execute("SELECT uid FROM pending"):
                    self.flag_messages(row["uid"])
            db.execute("CREATE UNIQUE INDEX IF NOT EXISTS pending_challenge ON pending(challenge)")
            # Preserve attempts and deadlines when upgrading from the time-based version.
            for row in db.execute("SELECT uid, deadline FROM pending WHERE challenge IS NULL").fetchall():
                db.execute("UPDATE pending SET challenge = ? WHERE uid = ?", (self.new_challenge(), row["uid"]))
                if row["deadline"] > self.now():
                    self.migrated.add(row["uid"])

    def new_challenge(self):
        while True:
            digits = f"{secrets.randbelow(100_000_000):08d}"
            if not self.db.execute("SELECT 1 FROM pending WHERE challenge = ?", (digits,)).fetchone():
                return digits

    def receive(self, updates):
        """Commit work and the polling offset together, before acknowledging updates."""
        # A full getUpdates page may have more on-time answers behind it after an outage.
        if len(updates) < 100:
            self.polled_until = self.now()
        if not updates:
            return
        touched = {}
        with self.db:
            offset, enabled, timeout = self.db.execute("SELECT next_update, enabled, timeout FROM settings").fetchone()
            first = offset
            for update in updates:
                seq = update["update_id"]
                if seq < offset:
                    continue
                offset = seq + 1
                event = update.get("chat_member")
                msg = update.get("message") or update.get("edited_message")
                query = update.get("callback_query")
                if query:
                    # The original group reminder identifies the member, never client-supplied button data.
                    source = query.get("message")
                    action = query.get("data")
                    target = None
                    if source and source["chat"]["id"] == self.chat and action in ("approve", "reject", "ban"):
                        target = self.db.execute("SELECT uid FROM pending WHERE reminder = ?",
                                                 (source["message_id"],)).fetchone()
                    uid = target["uid"] if target else 0
                    can_close = bool(target) and action == "approve"
                    payload = {"callback_query": {
                        "id": query["id"], "actor": query["from"]["id"], "action": action,
                        "reminder": source["message_id"] if target else None, "received": self.now(),
                    }}
                elif event and event["chat"]["id"] == self.chat:
                    new = event["new_chat_member"]
                    # Skip mute echoes so a slow verification prompt cannot hold up cleanup.
                    if new["status"] == "restricted" and present(new) and present(event["old_chat_member"]):
                        continue
                    uid = new["user"]["id"]
                    joining = (not present(event["old_chat_member"]) and present(new)
                               and new["status"] in ("member", "restricted"))
                    if joining and enabled and not new["user"]["is_bot"]:
                        self.open_join_window(uid, event["date"], timeout, seq)
                        touched[uid] = 0
                    can_close = not joining
                    payload = {"chat_member": {
                        "date": event["date"], "from": {"id": event["from"]["id"]},
                        "new_chat_member": new,
                        "old_chat_member": event["old_chat_member"],
                        "via_join_request": event.get("via_join_request"),
                        "invite_link": bool(event.get("invite_link") or event.get("via_chat_folder_invite_link")),
                    }}
                elif msg and msg["chat"]["id"] == self.chat and msg.get("new_chat_members"):
                    # The sender may be the inviter. Only the listed newcomers are subject to cleanup.
                    if not enabled:
                        continue
                    for user in msg["new_chat_members"]:
                        if user.get("is_bot"):
                            continue
                        uid = user["id"]
                        self.open_join_window(uid, msg["date"], timeout, seq, msg["message_id"])
                        touched[uid] = 0
                    continue
                elif msg and msg["chat"]["id"] == self.chat and msg.get("left_chat_member"):
                    # Order a leave notice with replies, even if chat_member is still in transit.
                    user = msg["left_chat_member"]
                    uid = user["id"]
                    can_close = True
                    payload = {"chat_member": {
                        "date": msg["date"], "new_chat_member": {"status": "left", "user": user},
                    }}
                elif msg and (msg["chat"]["id"] == self.chat or msg["chat"].get("type") == "private"):
                    group = msg["chat"]["id"] == self.chat
                    if msg.get("sender_chat"):
                        # Only anonymous admins speak as this supergroup. Channel senders are unrelated.
                        if not group or msg["sender_chat"]["id"] != self.chat:
                            continue
                        uid = self.chat
                    elif not msg.get("from") or msg["from"]["is_bot"]:
                        continue
                    else:
                        uid = msg["from"]["id"]
                    if group and uid != self.chat:
                        if not msg["message_id"]:
                            continue
                        self.db.execute("""
                            INSERT OR IGNORE INTO group_messages(mid, uid, sent, seq) VALUES (?,?,?,?)
                        """, (msg["message_id"], uid, msg["date"], seq))
                        touched.setdefault(uid, first)
                    if not msg.get("text") or "message" not in update:
                        continue
                    text = msg["text"].strip()
                    if ping := PING.fullmatch(text):
                        target = ping[1] or ping[2]
                        if target and target.lower() != self.username.lower():
                            continue
                        can_close = False
                        payload = {"ping": {"chat": msg["chat"]["id"], "message_id": msg["message_id"]}}
                    elif group:
                        continue
                    else:
                        code = text if re.fullmatch("[0-9]{6}", text) else None
                        can_close = code is not None
                        payload = {"message": {
                            "from": {"id": uid, "first_name": msg["from"]["first_name"]},
                            "date": msg["date"], "message_id": msg["message_id"],
                            "command": text if text.startswith("/") else None,
                            "code": code,
                        }}
                else:
                    continue
                self.db.execute("INSERT INTO inbox VALUES (?,?,?,?)", (seq, uid, json.dumps(payload), can_close))
            for uid, start in touched.items():
                self.flag_messages(uid, start)
            self.db.execute("UPDATE settings SET next_update = ?", (offset,))

    def open_join_window(self, uid, joined, timeout, seq, notice_mid=None):
        # Use the earliest confirmed join. A notice also orders posts within that second.
        started = joined
        if notice_mid is not None:
            if self.db.execute("""
                SELECT 1 FROM closed WHERE uid = :uid AND (ended > :joined
                    OR (ended = :joined AND (joined IS NOT NULL OR last_seq IS NULL)))
                UNION ALL SELECT 1 FROM pending WHERE uid = :uid AND joined < :joined
            """, {"uid": uid, "joined": joined}).fetchone():
                return
        else:
            window = self.db.execute("SELECT * FROM join_windows WHERE uid = ?", (uid,)).fetchone()
            if window and window["started"] <= joined < window["ends"]:
                return
            if not window and not self.db.execute("""
                SELECT 1 FROM closed WHERE uid = ?
                UNION ALL SELECT 1 FROM inbox WHERE uid = ? AND can_close
            """, (uid, uid)).fetchone():
                started -= JOIN_SKEW
        self.db.execute("""
            INSERT OR REPLACE INTO join_windows (uid, notice_mid, started, ends, opened_seq) VALUES (?,?,?,?,?)
        """, (uid, notice_mid, started, joined + timeout, seq))

    def flag_messages(self, uid, first=0):
        # Resolve a queued reply/leave before deleting either a later post or a rejoin's backlog.
        changed = self.db.execute("""
            UPDATE group_messages AS m
            SET due = COALESCE((SELECT max(due) FROM group_messages WHERE due IS NOT NULL), 0)
            WHERE uid = ? AND seq >= ? AND due IS NULL
            AND NOT EXISTS (SELECT 1 FROM closed prev WHERE prev.uid = m.uid AND prev.joined IS NULL
                            AND prev.ended = m.sent AND m.seq <= prev.last_seq)
            AND (
                EXISTS (SELECT 1 FROM join_windows w LEFT JOIN pending p ON p.uid = w.uid
                        WHERE w.uid = m.uid AND m.sent >= w.started AND m.mid > COALESCE(w.notice_mid, 0)
                        AND (p.uid IS NOT NULL OR m.sent < w.ends)
                        AND NOT EXISTS (SELECT 1 FROM inbox i WHERE i.uid = m.uid AND i.can_close
                                        AND i.seq > COALESCE(p.start_seq, 0) AND i.seq < max(m.seq, w.opened_seq)))
                OR EXISTS (SELECT 1 FROM closed c WHERE c.uid = m.uid AND m.sent >= c.joined
                           AND m.mid > COALESCE(c.notice_mid, 0)
                           AND (m.sent < c.ended OR (m.sent = c.ended AND
                                (c.last_seq IS NULL OR m.seq <= c.last_seq))))
            )
        """, (uid, first)).rowcount
        if changed:
            self.cleanup.set()

    def close_join_window(self, uid, ended, seq):
        # Keep the original lower bound for late posts and edits, also across a restart.
        # An earlier exit cannot close a later rejoin or extend an expired notice.
        window = self.db.execute("""
            SELECT started, notice_mid FROM join_windows WHERE uid = :uid AND started <= :ended
            AND (EXISTS (SELECT 1 FROM pending WHERE uid = :uid)
                 OR (ends > :ended AND (:seq IS NULL OR opened_seq <= :seq)))
        """, {"uid": uid, "ended": ended, "seq": seq}).fetchone()
        self.db.execute("""
            INSERT INTO closed (uid, joined, ended, last_seq, notice_mid) VALUES (?,?,?,?,?)
        """, (uid, window and window["started"], ended, seq, window and window["notice_mid"]))
        if window:
            self.db.execute("DELETE FROM join_windows WHERE uid = ?", (uid,))
            self.flag_messages(uid)

    async def flush(self):
        self.cleanup.clear()
        while True:
            messages = self.db.execute("""
                SELECT mid, sent FROM group_messages WHERE due <= ? ORDER BY due, mid LIMIT 100
            """, (self.now(),)).fetchall()
            if not messages:
                return
            ids = [m["mid"] for m in messages]
            age = self.now() - min(m["sent"] for m in messages)
            logging.info("请求删除群消息 %s，最早一条已发出 %d 秒", ids, max(0, age))
            await self.remove_ads(ids)

    async def remove_ads(self, ids):
        try:
            await asyncio.to_thread(self.api, "deleteMessages", chat_id=self.chat, message_ids=ids)
        except TelegramError as error:
            if error.code == 400 and len(ids) > 1:
                # Isolate a non-deletable message without losing the rest of its batch.
                half = len(ids) // 2
                await self.remove_ads(ids[:half])
                await self.remove_ads(ids[half:])
                return
            logging.warning("清理 %s 条群消息失败，%s", len(ids), error)
            if error.code != 400:
                due = self.now() + max(1, error.delay)
                with self.db:
                    self.db.execute("UPDATE group_messages SET due = ? WHERE due < ?", (due, due))
                return
        with self.db:
            self.db.executemany("DELETE FROM group_messages WHERE mid = ?", [(mid,) for mid in ids])

    async def process(self, item):
        seq, uid = item["seq"], item["uid"]
        data = json.loads(item["payload"])
        query = data.get("callback_query")
        try:
            if query:
                await self.moderate(uid, query, seq)
            elif "ping" in data:
                ping = data["ping"]
                allowed = uid == self.chat
                if not allowed:
                    member = await self.call("getChatMember", chat_id=self.chat, user_id=uid)
                    allowed = member["status"] in ("creator", "administrator")
                if allowed:
                    await self.send(ping["chat"], "Pong!", reply_parameters={"message_id": ping["message_id"]})
            elif "chat_member" in data:
                await self.membership(data["chat_member"], seq)
            else:
                await self.private(data["message"], seq)
        except TelegramError as error:
            if query:
                await self.answer(query, "操作未确认，请检查成员状态和机器人权限。")
            elif error.code != 400:
                raise
            logging.warning("处理更新 %s 失败，%s", seq, error)
        with self.db:
            self.db.execute("DELETE FROM inbox WHERE seq = ?", (seq,))
            self.flag_messages(uid)

    def ready(self):
        return self.migrated | {r[0] for r in self.db.execute(
            "SELECT uid FROM inbox UNION SELECT uid FROM pending WHERE deadline <= ?", (self.polled_until,))}

    async def handle(self, uid):
        # Only one task at a time owns this member's transitions.
        if uid in self.migrated:
            self.migrated.remove(uid)
            await self.prompt(self.pending(uid))
        while item := self.db.execute("SELECT * FROM inbox WHERE uid = ? ORDER BY seq LIMIT 1", (uid,)).fetchone():
            await self.process(item)
        row = self.pending(uid)
        if row and row["deadline"] <= self.polled_until:
            await self.timeout(row)

    def prune(self):
        now = self.now()
        with self.db:
            self.db.execute("DELETE FROM cooling WHERE expires <= ?", (now,))
            self.db.execute("DELETE FROM join_windows WHERE ends < ? AND uid NOT IN (SELECT uid FROM pending)",
                            (now - 86400,))
            self.db.execute("DELETE FROM closed WHERE ended < ?", (now - 86400,))
            self.db.execute("DELETE FROM group_messages WHERE sent < ? AND due IS NULL", (now - 86400,))
            self.db.execute("DELETE FROM group_messages WHERE sent <= ?", (now - 172800,))

    async def call(self, method, **params):
        # Leave worker capacity for polling, deletion and mutes even when prompts stall.
        limit = self.notifications if method in ("sendMessage", "deleteMessages") else self.moderation
        async with limit:
            return await asyncio.to_thread(self.api, method, **params)

    async def set_menu(self, scope, menu):
        try:
            if menu is None:
                await self.call("deleteMyCommands", scope=scope)
            else:
                commands = [{"command": usage.split()[0], "description": description}
                            for usage, description in menu.items()]
                await self.call("setMyCommands", scope=scope, commands=commands)
        except TelegramError as error:
            logging.warning("更新命令菜单 %s 失败，%s", scope, error)

    async def register_menus(self):
        await self.set_menu({"type": "chat_administrators", "chat_id": self.chat}, PING_MENU)
        await self.set_menu({"type": "all_private_chats"}, PRIVATE_MENU)
        try:
            admins = await self.call("getChatAdministrators", chat_id=self.chat)
        except TelegramError as error:
            logging.warning("获取群管理员列表失败，%s", error)
            return
        for admin in admins:
            user = admin["user"]
            if not user["is_bot"]:
                await self.set_menu({"type": "chat", "chat_id": user["id"]}, STAFF_MENUS[admin["status"]])

    def pending(self, uid):
        return self.db.execute("SELECT * FROM pending WHERE uid = ?", (uid,)).fetchone()

    def departure_queued(self, uid, seq):
        for item in self.db.execute("SELECT payload FROM inbox WHERE uid = ? AND seq > ?", (uid, seq)):
            event = json.loads(item["payload"]).get("chat_member")
            if event and not present(event["new_chat_member"]):
                return True
        return False

    async def send(self, chat, text, **options):
        try:
            result = await self.call("sendMessage", chat_id=chat, text=text, parse_mode="HTML",
                                     link_preview_options={"is_disabled": True}, **options)
            return result["message_id"]
        except TelegramError as error:
            # A first-time user must open the group link. A failed DM must not undo a mute.
            if error.code != 403 or chat == self.chat:
                logging.warning("%s", error)
            return None

    async def delete(self, chat, *ids):
        ids = [mid for mid in ids if mid is not None]
        if ids:
            try:
                await self.call("deleteMessages", chat_id=chat, message_ids=ids)
            except TelegramError as error:
                logging.warning("%s", error)

    async def restrict(self, uid, muted):
        await self.call("restrictChatMember", chat_id=self.chat, user_id=uid,
                        permissions=dict.fromkeys(PERMISSIONS, not muted),
                        use_independent_chat_permissions=True)

    async def release(self, row):
        if not row["mute_failed"]:
            await self.restrict(row["uid"], muted=False)

    async def finish(self, row, ended, seq=None, message_id=None):
        uid = row["uid"]
        with self.db:
            self.close_join_window(uid, ended, seq)
            self.db.execute("DELETE FROM pending WHERE uid = ?", (uid,))
        await self.delete(uid, row["prompt"], message_id)
        await self.delete(self.chat, row["reminder"])

    async def kick(self, uid):
        # Without only_if_banned, Telegram removes a current member and permits immediate rejoin.
        await self.call("unbanChatMember", chat_id=self.chat, user_id=uid, only_if_banned=False)

    async def membership(self, event, seq):
        new = event["new_chat_member"]
        old = event.get("old_chat_member", {})
        user = new["user"]
        uid = user["id"]
        menu = STAFF_MENUS.get(new["status"])
        if menu != STAFF_MENUS.get(old.get("status")) and not user["is_bot"]:
            await self.set_menu({"type": "chat", "chat_id": uid}, menu)
        row = self.pending(uid)
        if not present(new) or new["status"] in ("administrator", "creator"):
            if row:
                await self.finish(row, event["date"], seq)
            elif present(new):
                # An exempt admin has no unverified session or departure to backfill.
                with self.db:
                    self.db.execute("DELETE FROM join_windows WHERE uid = ? AND started <= ?", (uid, event["date"]))
                    self.db.execute("INSERT INTO closed (uid, ended) VALUES (?,?)", (uid, event["date"]))
            else:
                with self.db:
                    self.close_join_window(uid, event["date"], seq)
            return
        if present(old):
            if row and new["status"] == "member" and old["status"] == "restricted":
                await self.finish(row, event["date"], seq)
            return

        joined = event["date"]
        if row and row["start_seq"] != seq:
            await self.finish(row, joined, seq)
            row = None
        if self.db.execute("SELECT 1 FROM cooling WHERE uid = ? AND expires > ?", (uid, joined)).fetchone():
            await self.kick(uid)
            with self.db:
                self.close_join_window(uid, self.now(), None)
            return
        settings = self.db.execute("SELECT * FROM settings").fetchone()
        if not row and not settings["enabled"]:
            return
        if user["is_bot"]:
            actor = event["from"]["id"]
            if actor != uid and not event["invite_link"] and not event["via_join_request"]:
                inviter = await self.call("getChatMember", chat_id=self.chat, user_id=actor)
                if inviter["status"] in ("creator", "administrator"):
                    return
            await self.kick(uid)
            return

        if not row:
            with self.db:
                self.db.execute("""
                    INSERT INTO pending (uid, joined, deadline, remaining, cooldown, challenge, start_seq)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                """, (uid, joined, joined + settings["timeout"], settings["attempts"],
                      settings["cooldown"], self.new_challenge(), seq))
                self.open_join_window(uid, joined, settings["timeout"], seq)
                self.flag_messages(uid)
            row = self.pending(uid)
        if self.departure_queued(uid, seq):
            return
        try:
            await self.restrict(uid, muted=True)
        except TelegramError as error:
            if error.code != 400:
                raise
            # A rejected mute alone is not evidence that the user has left.
            try:
                member = await self.call("getChatMember", chat_id=self.chat, user_id=uid)
            except TelegramError as lookup:
                if lookup.code == 400:
                    await self.finish(row, self.now())
                raise
            if not present(member) or member["status"] in ("administrator", "creator"):
                await self.finish(row, self.now())
                return
            logging.warning("成员 %s 禁言失败，继续验证和清理群消息，%s", uid, error)
            with self.db:
                self.db.execute("UPDATE pending SET mute_failed = 1 WHERE uid = ?", (uid,))
        if self.departure_queued(uid, seq):
            return
        seconds = row["deadline"] - joined
        cooldown = row["cooldown"]
        rejoin = f"并需要等待 {cooldown} 秒后才可申请重新加入" if cooldown else "，可立即申请重新加入"
        keyboard = [
            [{"text": "私聊验证", "url": f"https://t.me/{self.username}?start=verify"},
             {"text": "直接通过", "callback_data": "approve"}],
            [{"text": "直接拒绝", "callback_data": "reject"},
             {"text": "永久封禁", "callback_data": "ban"}],
        ]
        reminder = await self.send(
            self.chat, f"{mention(user)}，请在 {seconds} 秒内私聊机器人完成 TCQT 验证，超时将移出群组{rejoin}。",
            reply_markup={"inline_keyboard": keyboard},
        )
        with self.db:
            self.db.execute("UPDATE pending SET reminder = ? WHERE uid = ?", (reminder, uid))
        await self.prompt(row)

    async def answer(self, query, text):
        try:
            await self.call("answerCallbackQuery", callback_query_id=query["id"], text=text)
        except TelegramError as error:
            # An expired notification must never replay a moderation action.
            logging.warning("回复管理按钮失败，%s", error)

    async def moderate(self, uid, query, seq):
        row = self.pending(uid)
        if not row or row["reminder"] != query["reminder"] or query["received"] >= row["deadline"]:
            return await self.answer(query, "这次验证已结束或提醒已失效。")
        actor = await self.call("getChatMember", chat_id=self.chat, user_id=query["actor"])
        if not (actor["status"] == "creator"
                or (actor["status"] == "administrator" and actor.get("can_restrict_members"))):
            return await self.answer(query, "仅群主或有封禁成员权限的管理员可以操作。")
        if self.departure_queued(uid, seq):
            return await self.answer(query, "该成员已离群。")

        approved = query["action"] == "approve"
        if approved:
            await self.release(row)
            result = "已通过验证。"
            notice = "管理员已通过你的入群验证。"
        elif query["action"] == "ban":
            await self.call("banChatMember", chat_id=self.chat, user_id=uid)
            result = "已永久封禁。"
            notice = "管理员已将你永久封禁。"
        else:
            wait = await self.reject(row)
            result = f"已移出群组，冷静期 {row['cooldown']} 秒。" if row["cooldown"] else "已移出群组。"
            notice = f"管理员已拒绝你的入群验证，已移出群组。{wait}可重新加入。"
        await asyncio.gather(
            self.finish(row, query["received"] if approved else self.now(), seq if approved else None),
            self.answer(query, result),
            self.send(uid, notice),
        )

    async def private(self, msg, seq):
        user = msg["from"]
        uid = user["id"]
        row = self.pending(uid)
        command = msg["command"]
        if command and not (row and command.split()[0] == "/start"):
            await self.command(uid, command)
            return
        code = msg["code"]
        if not row:
            if code:
                await self.delete(uid, msg["message_id"])
            await self.send(uid, "你目前没有待完成的入群验证。")
            return
        sent = msg["date"]
        if sent < row["joined"]:
            return
        if sent >= row["deadline"]:
            if code:
                await self.delete(uid, msg["message_id"])
            await self.timeout(row)
            return
        if not code:
            await self.prompt(row)
            return
        if hmac.compare_digest(code, group_code(self.key, row["challenge"])):
            await self.release(row)
            await self.finish(row, sent, seq, msg["message_id"])
            await self.send(self.chat, f"{mention(user)} 验证通过，用时 {sent - row['joined']} 秒。")
            await self.send(uid, "验证通过。" if row["mute_failed"] else "验证通过，已解除禁言。")
            return

        remaining = row["remaining"] - 1
        if remaining:
            with self.db:
                self.db.execute("UPDATE pending SET remaining = ? WHERE uid = ?", (remaining, uid))
                self.db.execute("DELETE FROM inbox WHERE seq = ?", (seq,))
                self.flag_messages(uid)
            await self.delete(uid, msg["message_id"])
            await self.prompt(self.pending(uid), wrong=True)
            return

        wait = await self.reject(row)
        await self.finish(row, self.now(), message_id=msg["message_id"])
        await self.send(uid, f"验证次数已用完，已移出群组。{wait}可重新加入。")

    async def reject(self, row):
        uid = row["uid"]
        cooldown = row["cooldown"]
        if cooldown:
            # Start the cooldown after queueing. Telegram treats bans under 30 seconds as permanent.
            async with self.moderation:
                until = self.now() + cooldown
                await asyncio.to_thread(self.api, "banChatMember", chat_id=self.chat, user_id=uid, until_date=until)
            with self.db:
                self.db.execute("INSERT OR REPLACE INTO cooling VALUES (?, ?)", (uid, until))
        else:
            await self.kick(uid)
        return f"{cooldown} 秒后" if cooldown else "现在"

    async def prompt(self, row, wrong=False):
        uid = row["uid"]
        heading = "验证码错误，请核对挑战码。" if wrong else "TCQT 入群验证"
        mid = await self.send(
            uid, f"<b>{heading}</b>\n\n"
            f"挑战码  <code>{row['challenge']}</code>\n\n"
            "请将 TCQT 更新至 <b>4.1.0 r793</b> 或更高版本，旧版没有入群验证入口。\n\n"
            "打开模块设置 → 关于 TCQT，连续点击 5 次「构建时间」。"
            "输入上面的 8 位挑战码，把生成的 6 位验证码发到这里。\n\n"
            f"入群后 {row['deadline'] - row['joined']} 秒内有效，还可尝试 {row['remaining']} 次。",
        )
        if mid:
            await self.delete(uid, row["prompt"])
            with self.db:
                self.db.execute("UPDATE pending SET prompt = ? WHERE uid = ?", (mid, uid))

    async def timeout(self, row):
        uid = row["uid"]
        member = await self.call("getChatMember", chat_id=self.chat, user_id=uid)
        # Never undo an existing ban or a moderator's manual release.
        if ((member["status"] == "restricted" and member["is_member"])
                or (row["mute_failed"] and member["status"] == "member")):
            wait = await self.reject(row)
            await self.send(uid, f"验证超时，已移出群组。{wait}可申请重新加入。")
        await self.finish(row, self.now())

    async def command(self, uid, text):
        member = await self.call("getChatMember", chat_id=self.chat, user_id=uid)
        role = member["status"]
        name, *args = text[1:].split(" ")
        if text in ("/", "/help") or name == "start":
            if name == "start" and role not in STAFF_MENUS:
                await self.send(uid, "你目前没有待完成的入群验证。")
                return
            await self.send(uid, command_help(role))
            # A first DM makes the private scope available. Drop any stale override after demotion.
            await self.set_menu({"type": "chat", "chat_id": uid}, STAFF_MENUS.get(role))
            return
        if role != "creator":
            await self.send(uid, "仅群主可以使用管理命令。")
            return
        if name in RULES:
            low, high = RULES[name]
            value = int(args[0]) if len(args) == 1 and re.fullmatch("[0-9]{1,5}", args[0]) else -1
            if not (low <= value <= high or (name == "cooldown" and value == 0)):
                await self.send(uid, command_help(role))
                return
            with self.db:
                self.db.execute(f"UPDATE settings SET {name} = ?", (value,))
        elif name in ("enable", "disable") and not args:
            with self.db:
                self.db.execute("UPDATE settings SET enabled = ?", (name == "enable",))
        elif name != "status" or args:
            await self.send(uid, command_help(role))
            return
        rules = self.db.execute("SELECT * FROM settings").fetchone()
        count = self.db.execute("SELECT count(*) FROM pending").fetchone()[0]
        status = "已开启" if rules["enabled"] else "已暂停"
        await self.send(uid, f"入群验证{status}，当前待验证 {count} 人。\n"
                       f"验证时限 {rules['timeout']} 秒，最多尝试 {rules['attempts']} 次，"
                       f"冷静期 {rules['cooldown']} 秒。")

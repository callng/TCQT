import asyncio
import threading
import json
import os
from email.utils import formatdate
from pathlib import Path
import sqlite3
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import urllib3
from urllib3.contrib.socks import SOCKSProxyManager

from bot import Telegram, main, serve
from gate import Gate, TelegramError, group_code

KEY = b"12345678901234567890123456789012"
GROUP = -1001234567890
OWNER = 81
USER = 42
NOW = 1_111_111_100


class GroupCodeTest(unittest.TestCase):
    def test_matches_android_including_leading_zeroes(self):
        for challenge, expected in (
            ("72918463", "836216"), ("19384726", "674017"), ("99999999", "515689"),
            ("00000000", "372129"), ("00000008", "009531"), ("00123456", "612641"),
        ):
            self.assertEqual(group_code(KEY, challenge), expected)


class FakeTelegram:
    def __init__(self):
        self.calls = []
        self.members = {OWNER: {"status": "creator"}}
        self.blocked = set()

    def __call__(self, method, **params):
        self.calls.append((method, params))
        uid = params.get("user_id")
        if method == "getChatMember":
            return self.members.get(uid, {"status": "member"})
        if method == "getChatAdministrators":
            return [{**member, "user": {"id": user_id, "is_bot": False}}
                    for user_id, member in self.members.items() if member["status"] in ("creator", "administrator")]
        if method == "restrictChatMember":
            if params["permissions"]["can_send_messages"]:
                self.members[uid] = {"status": "member"}
            else:
                self.members[uid] = {"status": "restricted", "is_member": True}
        if method == "sendMessage":
            if params["chat_id"] in self.blocked:
                raise TelegramError("bot can't initiate conversation", 403)
            return {"message_id": len(self.calls)}
        return True

    def params(self, name):
        return [args for method, args in self.calls if method == name]


class GateTest(unittest.TestCase):
    def setUp(self):
        self.api = FakeTelegram()
        self.now = NOW
        self.api.now = lambda: self.now
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.seq = 0
        numbers = patch("gate.secrets.randbelow", side_effect=iter(range(8, 100)))
        numbers.start()
        self.addCleanup(numbers.stop)

    def drain(self):
        async def run():
            self.gate.receive([])
            for uid in self.gate.ready():
                await self.gate.handle(uid)
            await self.gate.flush()
        asyncio.run(run())

    def update(self, **data):
        self.seq += 1
        event = {"update_id": self.seq, **data}
        self.gate.receive([event])
        self.drain()
        return event

    def membership(self, old="left", new="member", uid=USER, chat=GROUP, bot=False, actor=None, **source):
        user = {"id": uid, "is_bot": bot, "first_name": "<A&B>"}
        return self.update(chat_member={
            **source,
            "chat": {"id": chat}, "date": self.now, "from": {"id": actor or uid},
            "old_chat_member": {"status": old, "user": user, "is_member": old == "restricted"},
            "new_chat_member": {"status": new, "user": user, "is_member": new == "restricted"},
        })

    def message(self, text, uid=USER, group=False):
        return self.update(message={
            "chat": {"id": GROUP if group else uid, "type": "supergroup" if group else "private"},
            "from": {"id": uid, "is_bot": False, "first_name": "<A&B>"},
            "text": text, "message_id": self.seq + 100, "date": self.now,
        })

    def click(self, label, actor=OWNER, *, reminder=None, chat=GROUP):
        if reminder is None:
            reminder = self.gate.pending(USER)["reminder"]
        keyboard = next(p["reply_markup"]["inline_keyboard"] for p in self.api.params("sendMessage")
                        if "reply_markup" in p)
        data = next(button["callback_data"] for row in keyboard for button in row if button["text"] == label)
        self.seq += 1
        return {"update_id": self.seq, "callback_query": {
            "id": str(self.seq), "from": {"id": actor}, "data": data,
            "message": {"chat": {"id": chat}, "message_id": reminder, "date": NOW},
        }}

    def test_bot_requires_direct_add_by_owner_or_admin(self):
        self.api.members[50] = {"status": "administrator"}
        self.membership(bot=True, uid=101, actor=OWNER)
        self.membership(bot=True, uid=102, actor=50)
        self.membership(bot=True, uid=103, actor=USER)
        self.membership(bot=True, uid=104)
        self.membership(bot=True, uid=105, actor=OWNER, via_join_request=True)
        self.membership(bot=True, uid=106, actor=50, invite_link={"name": "Test"})
        self.membership("member", "left", bot=True, uid=103)
        self.assertEqual([p["user_id"] for p in self.api.params("unbanChatMember")], [103, 104, 105, 106])
        self.assertFalse(self.api.params("sendMessage"))
        self.assertFalse(self.api.params("banChatMember"))
        self.membership(actor=OWNER)
        self.assertIsNotNone(self.gate.pending(USER))

    def test_first_dm_blocked_deep_link_success_cleanup(self):
        self.api.blocked.add(USER)
        self.membership()
        self.assertEqual(self.api.calls[0][0], "restrictChatMember")
        self.assertFalse(any(self.api.calls[0][1]["permissions"].values()))
        reminder = self.api.params("sendMessage")[0]
        self.assertEqual(reminder["chat_id"], GROUP)
        self.assertNotIn("00000008", reminder["text"])
        self.assertNotIn("009531", reminder["text"])
        self.assertIn("&lt;A&amp;B&gt;", reminder["text"])
        keyboard = reminder["reply_markup"]["inline_keyboard"]
        self.assertEqual([[b["text"] for b in row] for row in keyboard],
                         [["私聊验证", "直接通过"], ["直接拒绝", "永久封禁"]])
        self.assertEqual(reminder["reply_markup"]["inline_keyboard"][0][0]["url"],
                         "https://t.me/TestBot?start=verify")
        self.assertIsNone(self.gate.pending(USER)["prompt"])
        self.api.blocked.clear()
        self.message("/start verify")
        self.assertIn("构建时间", self.api.params("sendMessage")[-1]["text"])
        self.assertIn("<code>00000008</code>", self.api.params("sendMessage")[-1]["text"])
        row = self.gate.pending(USER)
        self.now += 599
        msg = self.message("009531")["message"]
        self.assertTrue(all(self.api.params("restrictChatMember")[-1]["permissions"].values()))
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.api.params("deleteMessages"), [
            {"chat_id": USER, "message_ids": [row["prompt"], msg["message_id"]]},
            {"chat_id": GROUP, "message_ids": [row["reminder"]]},
        ])
        self.assertIn("验证通过，用时 599 秒", self.api.params("sendMessage")[-2]["text"])
        self.message("009531")
        self.assertEqual(len(self.api.params("restrictChatMember")), 2)

    def test_only_owner_or_restricting_admin_can_moderate(self):
        self.membership()
        self.api.members[50] = {"status": "administrator", "can_restrict_members": False}
        for actor in (USER, 51, 50):
            for label in ("直接通过", "直接拒绝", "永久封禁"):
                click = self.click(label, actor)
                self.gate.receive([click])
                self.drain()
                answer = self.api.params("answerCallbackQuery")[-1]
                self.assertEqual(answer["callback_query_id"], click["callback_query"]["id"])
                self.assertIn("权限", answer["text"])
        self.assertEqual(len(self.api.params("restrictChatMember")), 1)
        self.assertFalse(self.api.params("unbanChatMember") + self.api.params("banChatMember"))
        self.assertEqual(self.gate.pending(USER)["remaining"], 3)
        self.api.members[50]["can_restrict_members"] = True
        self.gate.receive([self.click("直接通过", 50)])
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.api.members[USER]["status"], "member")

    def test_admin_approval_after_restart_preserves_posts_after_click(self):
        self.membership()
        row = self.gate.pending(USER)
        self.now += 120
        self.gate.receive([self.group_event(820, self.now), self.click("直接通过"),
                           self.group_event(821, self.now), self.click("永久封禁")])
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.assertTrue(self.api.params("restrictChatMember")[-1]["permissions"]["can_send_messages"])
        self.assertFalse(self.api.params("banChatMember"))
        self.assertEqual(len(self.api.params("answerCallbackQuery")), 2)
        self.assertIn({"chat_id": USER, "message_ids": [row["prompt"]]}, self.api.params("deleteMessages"))
        self.assertIn({"chat_id": GROUP, "message_ids": [row["reminder"]]}, self.api.params("deleteMessages"))
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [821])

    def test_reject_uses_members_cooldown_and_removes_early_rejoins(self):
        self.membership()
        self.message("/cooldown 0", OWNER)
        self.now += 10
        self.gate.receive([self.click("直接拒绝")])
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.api.params("banChatMember"),
                         [{"chat_id": GROUP, "user_id": USER, "until_date": self.now + 300}])
        self.message("009531")
        self.assertEqual(len(self.api.params("restrictChatMember")), 1)
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.now += 299
        self.membership()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(len(self.api.params("unbanChatMember")), 1)
        self.now += 1
        self.membership()
        self.assertEqual(self.gate.pending(USER)["cooldown"], 0)
        self.gate.receive([self.click("直接拒绝")])
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(len(self.api.params("unbanChatMember")), 2)
        self.assertEqual(len(self.api.params("banChatMember")), 1)

    def test_permanent_ban_only_affects_target_and_has_no_expiry(self):
        self.api.members[50] = {"status": "administrator", "can_restrict_members": True}
        self.membership()
        self.membership(uid=52)
        reminder = self.gate.pending(52)["reminder"]
        self.gate.receive([self.click("永久封禁", 50, reminder=reminder),
                           self.click("直接通过", reminder=reminder)])
        self.drain()
        self.assertIsNotNone(self.gate.pending(USER))
        self.assertIsNone(self.gate.pending(52))
        self.assertEqual(self.api.params("banChatMember"), [{"chat_id": GROUP, "user_id": 52}])
        self.assertFalse(self.db.execute("SELECT * FROM cooling WHERE uid = 52").fetchone())
        self.assertFalse(self.api.params("unbanChatMember"))
        self.assertEqual(len(self.api.params("restrictChatMember")), 2)

    def test_stale_foreign_and_unknown_buttons_never_moderate(self):
        self.membership()
        old = self.gate.pending(USER)["reminder"]
        self.membership("restricted", "left")
        self.membership()
        stale = self.click("永久封禁", reminder=old)
        other = self.click("直接通过", chat=-123)
        invalid = self.click("直接拒绝")
        invalid["callback_query"]["data"] = "unexpected"
        self.gate.receive([stale, other, invalid])
        self.drain()
        self.assertEqual(len(self.api.params("answerCallbackQuery")), 3)
        self.assertFalse(self.api.params("banChatMember") + self.api.params("unbanChatMember"))
        self.assertEqual(len(self.api.params("restrictChatMember")), 2)
        self.assertIsNotNone(self.gate.pending(USER))

    def test_moderation_failures_leave_verification_active_and_clean_ads(self):
        self.membership()
        for failed, label in (("getChatMember", "直接通过"), ("banChatMember", "直接拒绝")):
            def api(method, **params):
                if method == failed:
                    raise TelegramError("request failed", 403)
                return self.api(method, **params)

            self.gate.api = api
            self.gate.receive([self.click(label), self.group_event(830 + self.seq, self.now)])
            with self.assertLogs(level="WARNING"):
                self.drain()
            self.assertIn("未确认", self.api.params("answerCallbackQuery")[-1]["text"])
            self.assertIsNotNone(self.gate.pending(USER))
            self.assertFalse(self.db.execute("SELECT * FROM cooling").fetchone())
            self.assertFalse(self.db.execute("SELECT * FROM group_messages").fetchone())
        self.assertEqual(len(self.api.params("restrictChatMember")), 1)

    def test_admin_feedback_does_not_wait_for_member_notification_or_repeat_ban(self):
        self.membership()
        responded = threading.Event()
        delayed = threading.Event()

        def api(method, **params):
            if method == "sendMessage" and not responded.wait(1):
                delayed.set()
            if method == "answerCallbackQuery":
                responded.set()
                raise TelegramError("query too old", 400)
            return self.api(method, **params)

        self.gate.api = api
        self.gate.receive([self.click("永久封禁")])
        with self.assertLogs(level="WARNING"):
            self.drain()
        self.assertTrue(responded.is_set())
        self.assertFalse(delayed.is_set())
        self.assertIsNone(self.gate.pending(USER))
        self.assertFalse(self.gate.ready())
        self.assertEqual(len(self.api.params("banChatMember")), 1)

    def test_verified_or_timed_out_session_cannot_be_permanently_banned_from_its_reminder(self):
        self.membership()
        old = self.gate.pending(USER)["reminder"]
        self.message("009531")
        self.gate.receive([self.click("永久封禁", reminder=old)])
        self.drain()
        self.assertFalse(self.api.params("banChatMember"))
        self.membership()
        self.now += 600
        self.gate.receive([self.click("永久封禁")])
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.api.params("banChatMember"),
                         [{"chat_id": GROUP, "user_id": USER, "until_date": self.now + 300}])

    def test_simultaneous_joins_redraw_duplicate_and_isolate_answers(self):
        with patch("gate.secrets.randbelow", side_effect=[8, 8, 72918463]):
            self.membership()
            self.membership(uid=52)
        self.assertEqual(self.gate.pending(52)["challenge"], "72918463")
        self.message("009531", uid=52)
        self.assertEqual(self.gate.pending(52)["remaining"], 2)
        self.message("009531")
        self.message("836216", uid=52)
        self.assertIsNone(self.gate.pending(USER))
        self.assertIsNone(self.gate.pending(52))

    def test_reopen_and_restart_keep_session_rejoin_replaces_it(self):
        self.membership()
        self.assertIn("4.1.0 r793", self.api.params("sendMessage")[-1]["text"])
        self.message("00000008")
        self.assertEqual(self.gate.pending(USER)["remaining"], 3)
        self.message("000000")
        self.assertIn("00000008", self.api.params("sendMessage")[-1]["text"])
        self.assertIn("4.1.0 r793", self.api.params("sendMessage")[-1]["text"])
        self.now += 100
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.message("/start verify")
        prompt = self.api.params("sendMessage")[-1]["text"]
        self.assertIn("4.1.0 r793", prompt)
        self.assertIn("00000008", prompt)
        self.assertIn("还可尝试 2 次", prompt)
        self.assertEqual(self.gate.pending(USER)["deadline"], NOW + 600)
        self.membership("restricted", "left")
        self.membership()
        self.assertEqual(self.gate.pending(USER)["challenge"], "00000009")
        self.message("009531")
        self.assertEqual(self.gate.pending(USER)["remaining"], 2)
        self.message("633208")
        self.assertIsNone(self.gate.pending(USER))

    def test_upgrade_keeps_previous_deadline_attempts_and_group_reminder(self):
        self.db.executescript(f"""
            DROP TABLE pending;
            CREATE TABLE pending (uid INTEGER PRIMARY KEY, joined INTEGER, deadline INTEGER,
                remaining INTEGER, cooldown INTEGER, reminder INTEGER, prompt INTEGER);
            INSERT INTO pending VALUES ({USER}, {NOW - 500}, {NOW + 100}, 1, 90, 123, 234);
            INSERT INTO pending VALUES (51, {NOW - 800}, {NOW - 200}, 3, 300, 567, NULL);
            UPDATE settings SET next_update = 12;
        """)
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        asyncio.run(self.gate.handle(USER))
        self.assertEqual(self.db.execute("SELECT next_update FROM settings").fetchone()[0], 12)
        self.assertEqual(len(self.api.params("sendMessage")), 1)
        self.assertIn("00000008", self.api.params("sendMessage")[0]["text"])
        row = self.gate.pending(USER)
        self.assertEqual((row["deadline"], row["remaining"], row["cooldown"], row["reminder"]),
                         (NOW + 100, 1, 90, 123))
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": USER, "message_ids": [234]}])
        self.seq = 11
        self.message("009531")
        self.assertIsNone(self.gate.pending(USER))

    def test_three_failures_replay_restart_and_rejoin(self):
        self.membership()
        self.message("12345")
        wrong = self.message("000000")
        self.gate.receive([wrong])
        self.drain()
        self.assertEqual(self.gate.pending(USER)["remaining"], 2)
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.message("000000")
        self.assertEqual(self.gate.pending(USER)["remaining"], 1)
        self.message("000000")
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.api.params("banChatMember"),
                         [{"chat_id": GROUP, "user_id": USER, "until_date": NOW + 300}])
        self.now += 290
        self.membership()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(len(self.api.params("unbanChatMember")), 1)
        self.now += 10
        self.drain()
        self.membership()
        self.assertEqual(self.gate.pending(USER)["remaining"], 3)

    def test_upgrade_retires_finished_windows_and_rescans_pending_ads(self):
        self.db.executescript(f"""
            DROP TABLE closed;
            CREATE TABLE closed (uid INTEGER, joined INTEGER, ended INTEGER, last_seq INTEGER);
            INSERT INTO closed VALUES ({USER}, {NOW - 180}, {NOW - 170}, 1);
            DROP TABLE join_windows;
            CREATE TABLE join_windows (uid INTEGER PRIMARY KEY, notice_mid INTEGER, started INTEGER, ends INTEGER);
            INSERT INTO join_windows VALUES ({USER}, NULL, {NOW - 195}, {NOW - 180});
            INSERT INTO join_windows VALUES (52, NULL, {NOW - 18}, {NOW - 3});
            INSERT INTO pending (uid, joined, deadline, remaining, cooldown, challenge)
                VALUES (52, {NOW - 3}, {NOW + 597}, 2, 300, '12345678');
            ALTER TABLE group_messages ADD COLUMN has_link INTEGER DEFAULT 0;
            INSERT INTO group_messages (mid, uid, sent, seq) VALUES
                (580, {USER}, {NOW - 100}, 2), (581, 52, {NOW - 6}, 3);
            UPDATE settings SET next_update = 4;
        """)
        self.seq = 3
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        asyncio.run(self.gate.flush())
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [581]}])
        self.membership()
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [580])

    def test_timeout_uses_announced_cooldown_after_restart(self):
        self.membership()
        self.assertIn("请在 600 秒内私聊机器人完成 TCQT 验证，超时将移出群组并需要等待 300 秒后才可申请重新加入。",
                      self.api.params("sendMessage")[0]["text"])
        self.message("/cooldown 60", OWNER)
        self.now += 599
        self.drain()
        self.assertIsNotNone(self.gate.pending(USER))
        self.now += 1
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.api.params("banChatMember"),
                         [{"chat_id": GROUP, "user_id": USER, "until_date": NOW + 900}])
        self.assertFalse(self.api.params("unbanChatMember"))
        self.assertIn("300 秒后可申请重新加入", self.api.params("sendMessage")[-1]["text"])
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.now += 299
        self.membership()
        self.assertIsNone(self.gate.pending(USER))
        self.now += 1
        self.gate.prune()
        self.membership()
        self.assertEqual(self.gate.pending(USER)["cooldown"], 60)
        self.assertIn("等待 60 秒", self.api.params("sendMessage")[-2]["text"])
        self.assertEqual(len(self.api.params("unbanChatMember")), 1)

    def test_cooldown_starts_when_the_ban_request_leaves_the_queue(self):
        self.message("/cooldown 60", OWNER)
        self.membership()
        self.now += 600

        async def run():
            self.gate.moderation = asyncio.Semaphore(1)
            async with self.gate.moderation:
                ban = asyncio.create_task(self.gate.reject(self.gate.pending(USER)))
                await asyncio.sleep(0)
                self.now += 5
            await ban

        asyncio.run(run())
        self.assertEqual(self.api.params("banChatMember")[0]["until_date"], self.now + 60)
        self.assertEqual(self.db.execute("SELECT expires FROM cooling").fetchone()[0], self.now + 60)

    def test_timeout_without_cooldown_allows_immediate_rejoin(self):
        self.message("/cooldown 0", OWNER)
        self.membership()
        self.assertIn("超时将移出群组，可立即申请重新加入。", self.api.params("sendMessage")[-2]["text"])
        self.now += 600
        self.drain()
        self.assertEqual(self.api.params("unbanChatMember"),
                         [{"chat_id": GROUP, "user_id": USER, "only_if_banned": False}])
        self.assertFalse(self.api.params("banChatMember"))
        self.assertIn("现在可申请重新加入", self.api.params("sendMessage")[-1]["text"])
        self.membership()
        self.assertEqual(self.gate.pending(USER)["deadline"], NOW + 1200)

    def test_correct_response_too_late_at_exact_deadline(self):
        self.membership()
        self.now = NOW + 600
        self.message("009531")
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.api.params("banChatMember"),
                         [{"chat_id": GROUP, "user_id": USER, "until_date": NOW + 900}])

    def test_group_and_private_menus_match_permissions(self):
        self.api.members[50] = {"status": "administrator"}
        asyncio.run(self.gate.register_menus())
        menus = {(p["scope"]["type"], p["scope"].get("chat_id")): [c["command"] for c in p["commands"]]
                 for p in self.api.params("setMyCommands")}
        self.assertEqual(self.api.params("getChatAdministrators"), [{"chat_id": GROUP}])
        self.assertEqual(menus, {
            ("chat_administrators", GROUP): ["ping"],
            ("all_private_chats", None): ["start", "help"],
            ("chat", 50): ["start", "help", "ping"],
            ("chat", OWNER): ["start", "help", "ping", "status", "enable", "disable",
                              "timeout", "attempts", "cooldown"],
        })

    def test_private_slash_and_help_use_live_role_and_preserve_verification(self):
        self.membership()
        self.api.members[50] = {"status": "administrator"}
        for text in ("/", "/help"):
            self.message(text)
            self.assertEqual(self.api.params("sendMessage")[-1]["text"], "/start 查看入群验证\n/help 查看可用命令")
            self.message(text, 50)
            help_text = self.api.params("sendMessage")[-1]["text"]
            self.assertIn("/ping", help_text)
            self.assertNotIn("/status", help_text)
            self.message(text, OWNER)
            self.assertIn("/timeout 600", self.api.params("sendMessage")[-1]["text"])
        self.assertEqual(self.gate.pending(USER)["remaining"], 3)
        self.message("/start verify")
        self.assertIn("00000008", self.api.params("sendMessage")[-1]["text"])
        self.api.members[OWNER] = {"status": "member"}
        self.message("/", OWNER)
        self.assertNotIn("/status", self.api.params("sendMessage")[-1]["text"])
        self.assertEqual(self.api.params("deleteMyCommands")[-1], {"scope": {"type": "chat", "chat_id": OWNER}})

    def test_private_menu_on_first_start_transfer_and_demotion(self):
        self.message("/start", OWNER)
        menu = self.api.params("setMyCommands")[-1]
        self.assertEqual(menu["scope"], {"type": "chat", "chat_id": OWNER})
        self.membership("creator", "administrator", uid=OWNER)
        self.assertEqual([c["command"] for c in self.api.params("setMyCommands")[-1]["commands"]],
                         ["start", "help", "ping"])
        self.membership("administrator", "creator", uid=50)
        self.assertEqual(self.api.params("setMyCommands")[-1],
                         {"scope": {"type": "chat", "chat_id": 50}, "commands": menu["commands"]})
        self.membership("administrator", "member", uid=OWNER)
        self.assertEqual(self.api.params("deleteMyCommands"), [{"scope": menu["scope"]}])

    def test_ping_in_group_and_private_checks_current_role_and_replies_in_place(self):
        self.api.members[50] = {"status": "administrator", "can_restrict_members": False}
        for text, uid, group in [("/ping", OWNER, True), ("@testbot   /ping", 50, True),
                                 ("/ping@TestBot", OWNER, True), ("/ping", 50, False)]:
            msg = self.message(text, uid, group)["message"]
            self.assertEqual(self.api.params("getChatMember")[-1], {"chat_id": GROUP, "user_id": uid})
            reply = self.api.params("sendMessage")[-1]
            self.assertEqual(reply["chat_id"], msg["chat"]["id"])
            self.assertEqual(reply["reply_parameters"]["message_id"], msg["message_id"])
            self.assertEqual(reply["text"], "Pong!")
        self.api.members[50] = {"status": "member"}
        self.message("@TestBot /ping", 50, group=True)
        self.message("/ping", 50)
        self.assertEqual(len(self.api.params("sendMessage")), 4)

    def test_ping_ignores_other_bots_chats_edits_and_non_commands(self):
        for text in ("@OtherBot /ping", "/ping@TestBot2", "hi /ping", "/ping now", "/pingpong", "@TestBot /disable"):
            self.message(text, OWNER, group=True)
        self.message("/ping@OtherBot", OWNER)
        self.message("@OtherBot /ping", OWNER)
        msg = self.group_event(901, uid=OWNER, text="/ping")["message"]
        self.update(edited_message=msg)
        self.update(message={**msg, "chat": {"id": -123, "type": "supergroup"}})
        self.update(message={**msg, "from": {"id": 99, "is_bot": True}})
        self.assertFalse(self.api.calls)

    def test_ping_accepts_anonymous_group_admin_but_not_channel_sender(self):
        self.gate.receive([self.group_event(910, sender_chat={"id": -123}, text="/ping"),
                           self.group_event(911, sender_chat={"id": GROUP}, text="@TestBot /ping",
                                            **{"from": {"id": 99, "is_bot": True}})])
        self.drain()
        self.assertFalse(self.api.params("getChatMember"))
        self.assertEqual([p["reply_parameters"]["message_id"] for p in self.api.params("sendMessage")], [911])

    def test_pending_member_ping_does_not_bypass_message_cleanup_or_trigger_prompt(self):
        self.membership()
        self.api.calls.clear()
        self.message("/ping")
        msg = self.message("@TestBot /ping", group=True)["message"]
        self.assertFalse(self.api.params("sendMessage"))
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [msg["message_id"]]}])
        self.assertEqual(self.gate.pending(USER)["remaining"], 3)

    def test_live_owner_only_and_rule_snapshot(self):
        self.api.members[50] = {"status": "administrator", "can_restrict_members": True}
        self.message("/disable", 50)
        self.message("/disable", OWNER, group=True)
        self.membership()
        self.message("/timeout 90", OWNER)
        self.message("/attempts 1", OWNER)
        self.message("/cooldown 0", OWNER)
        self.message("/cooldown 15", OWNER)
        self.message("/attempts 0", OWNER)
        self.assertEqual(self.gate.pending(USER)["deadline"], NOW + 600)
        self.assertEqual(self.gate.pending(USER)["remaining"], 3)
        self.membership(uid=51)
        self.assertEqual(self.gate.pending(51)["deadline"], NOW + 90)
        self.message("000000", uid=51)
        self.assertIsNone(self.gate.pending(51))
        self.assertEqual(self.api.params("unbanChatMember")[0]["user_id"], 51)
        self.assertFalse(self.api.params("banChatMember"))
        self.message("/disable", OWNER)
        self.api.members[OWNER] = {"status": "administrator"}
        self.message("/enable", OWNER)
        self.membership(uid=52)
        self.assertIsNone(self.gate.pending(52))
        self.api.members[50] = {"status": "creator"}
        self.message("/enable", 50)
        self.membership(uid=52)
        self.assertIsNotNone(self.gate.pending(52))

    def test_isolation_leave_and_manual_ban(self):
        self.membership(chat=-123)
        self.membership(new="administrator")
        self.assertEqual([method for method, _ in self.api.calls], ["setMyCommands"])
        self.membership()
        self.membership("member", "restricted")
        self.message("009531", uid=52)
        self.message("009531", group=True)
        self.assertEqual(len(self.api.params("restrictChatMember")), 1)
        self.assertEqual(self.api.params("deleteMessages")[-1]["chat_id"], GROUP)
        self.membership("restricted", "left")
        self.assertIsNone(self.gate.pending(USER))
        self.membership()
        self.api.members[USER] = {"status": "kicked"}
        self.now += 600
        self.drain()
        self.assertFalse(self.api.params("unbanChatMember"))
        self.assertFalse(self.api.params("banChatMember"))

    def group_event(self, mid, sent=NOW, uid=USER, **extra):
        self.seq += 1
        return {"update_id": self.seq, "message": {
            "chat": {"id": GROUP, "type": "supergroup"}, "from": {"id": uid, "is_bot": False},
            "date": sent, "message_id": mid, **extra,
        }}

    def test_join_notice_cleans_immediately_before_member_update(self):
        notice = self.group_event(490, uid=OWNER, new_chat_members=[
            {"id": USER, "is_bot": False}, {"id": 52, "is_bot": False},
        ])
        self.gate.receive([notice, self.group_event(491, text="ad"), self.group_event(492, uid=OWNER)])
        asyncio.run(self.gate.flush())
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [491]}])
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.gate.receive([self.group_event(493, uid=52, photo=[{}])])
        asyncio.run(self.gate.flush())
        self.assertEqual(self.api.params("deleteMessages")[-1]["message_ids"], [493])
        self.now += 11
        self.membership()
        self.assertEqual(len(self.api.params("restrictChatMember")), 1)
        self.message("009531")
        self.gate.receive([self.group_event(494, self.now, text="verified")])
        self.drain()
        self.assertFalse(any(494 in p["message_ids"] for p in self.api.params("deleteMessages")))

    def test_early_cleanup_stops_at_leave_and_respects_disabled_verification(self):
        self.gate.receive([
            self.group_event(510, uid=OWNER, new_chat_members=[{"id": USER}]),
            self.group_event(511, sticker={}),
            self.group_event(512, uid=OWNER, left_chat_member={"id": USER}),
            self.group_event(513, NOW + 1),
        ])
        self.drain()
        self.message("/disable", OWNER)
        self.gate.receive([self.group_event(514, new_chat_members=[{"id": 52}]), self.group_event(515, uid=52)])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [511]}])

    def test_delayed_join_recovers_all_recent_posts_without_sweeping_history(self):
        link = {"text": "example.org", "entities": [{"type": "url", "offset": 0, "length": 11}]}
        self.gate.receive([
            self.group_event(479, NOW - 5, **link),
            self.group_event(480, NOW - 4, sticker={}),
            self.group_event(481, NOW - 1, text="plain ad"),
            self.group_event(482, uid=52, **link),
            self.group_event(483, reply_to_message={"message_id": 20, "is_automatic_forward": True}, **link),
            self.group_event(484, caption="link", caption_entities=[
                {"type": "text_link", "offset": 0, "length": 4, "url": "https://example.org"},
            ]),
        ])
        self.assertNotIn("example.org", str(list(self.db.iterdump())))
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.now += 11
        self.membership()
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [480, 481, 483, 484]}])
        self.gate.receive([self.group_event(485, NOW, document={})])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages")[-1]["message_ids"], [485])
        self.message("009531")
        self.gate.receive([self.group_event(486, self.now, **link)])
        self.now += 2
        self.membership()
        self.assertFalse(any(486 in p["message_ids"] for p in self.api.params("deleteMessages")))

    def test_notice_covers_delayed_join_and_preserves_same_second_history(self):
        self.gate.receive([
            self.group_event(600, text="before notice"),
            self.group_event(602, photo=[{}]),
            self.group_event(601, new_chat_members=[{"id": USER}]),
            self.group_event(603, NOW + 15, sticker={}),
            self.group_event(604, NOW + 17, text="ad"),
        ])
        asyncio.run(self.gate.flush())
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [602, 603, 604]}])
        self.now += 20
        self.membership()
        self.message("009531")
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.gate.receive([self.group_event(605, NOW + 16), self.group_event(606, self.now)])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages")[-1]["message_ids"], [605])
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages ORDER BY mid")], [600, 606])

    def test_notice_is_lower_bound_even_when_member_update_has_same_timestamp(self):
        self.gate.receive([self.group_event(610), self.group_event(611, new_chat_members=[{"id": USER}])])
        self.membership()
        self.gate.receive([self.group_event(612)])
        self.message("009531")
        self.gate.receive([self.group_event(609), self.group_event(613)])
        self.drain()
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages ORDER BY mid")],
                         [609, 610, 613])

    def test_queued_start_does_not_hold_ads_behind_a_slow_prompt(self):
        self.membership()
        self.gate.receive([{"update_id": 2, "message": {
            "from": {"id": USER, "is_bot": False, "first_name": "Tester"},
            "date": NOW, "chat": {"id": USER, "type": "private"}, "message_id": 7, "text": "/start",
        }}])
        self.seq = 2
        self.gate.receive([self.group_event(620)])
        asyncio.run(self.gate.flush())
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [620]}])

    def test_later_notice_cannot_hide_posts_after_confirmed_join(self):
        self.seq = 1
        self.gate.receive([self.join_event(1, USER), self.group_event(625, NOW),
                           self.group_event(626, NOW + 1, new_chat_members=[{"id": USER}])])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [625]}])
        self.membership(uid=52)
        self.gate.receive([self.group_event(628, NOW + 1, new_chat_members=[{"id": 52}]),
                           self.group_event(627, NOW, uid=52)])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages")[-1]["message_ids"], [627])

    def test_queued_join_does_not_delay_cleanup(self):
        self.seq = 2
        self.gate.receive([self.join_event(1, USER), self.join_event(2, 52),
                           self.group_event(630, new_chat_members=[{"id": USER}]),
                           self.group_event(631), self.group_event(632, NOW - 2, uid=52)])
        asyncio.run(self.gate.flush())
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [631, 632]}])
        self.assertFalse(self.api.params("restrictChatMember"))

    def test_rejoining_existing_member_keeps_links_from_before_departure(self):
        self.gate.receive([self.group_event(520, entities=[{"type": "url"}])])
        self.now += 1
        self.membership("member", "left")
        self.now += 1
        self.membership()
        self.assertFalse(self.api.params("deleteMessages"))

    def test_rejoin_in_same_second_keeps_messages_from_before_leave(self):
        self.gate.receive([self.group_event(540)])
        self.membership("member", "left")
        self.gate.receive([self.group_event(541, new_chat_members=[{"id": USER}]), self.group_event(542)])
        asyncio.run(self.gate.flush())
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [542]}])
        self.membership()
        self.message("009531")
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [540])

    def test_rejoin_without_notice_respects_previous_leave_in_same_second(self):
        self.gate.receive([self.group_event(543)])
        self.membership("member", "left")
        self.gate.receive([self.group_event(544)])
        self.membership()
        self.message("009531")
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [543])

    def test_same_batch_leave_and_rejoin_keeps_normal_post_even_before_queue_drains(self):
        self.gate.receive([
            self.group_event(650, text="before leaving"),
            self.group_event(651, left_chat_member={"id": USER}),
            self.join_event(3, USER),
        ])
        self.seq = 3
        self.gate.receive([self.group_event(652, text="after rejoining")])
        asyncio.run(self.gate.flush())
        self.assertFalse(any(650 in row["message_ids"] for row in self.api.params("deleteMessages")))
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.drain()
        self.message("009531")
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [650])

    def test_prior_leave_does_not_close_later_notice_in_same_batch(self):
        self.gate.receive([
            self.group_event(660), self.group_event(661, left_chat_member={"id": USER}),
            self.group_event(662, new_chat_members=[{"id": USER}]), self.group_event(663),
        ])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [663]}])

    def test_expired_notice_does_not_retroactively_delete_normal_messages_on_exit(self):
        self.gate.receive([self.group_event(670, new_chat_members=[{"id": USER}])])
        self.now += 700
        self.gate.receive([self.group_event(671, NOW + 599), self.group_event(672, NOW + 600),
                           self.group_event(673, NOW + 699)])
        self.drain()
        self.membership("member", "left")
        self.gate.receive([self.group_event(674, NOW + 650)])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [671]}])

    def test_admin_join_notice_cannot_start_cleanup_after_exemption(self):
        self.membership(new="administrator")
        self.api.calls.clear()
        self.gate.receive([self.group_event(680, new_chat_members=[{"id": USER}]), self.group_event(681, NOW + 1)])
        self.drain()
        self.assertFalse(self.api.calls)

    def test_same_second_rejoin_without_any_departure_signal_cleans_whole_second(self):
        self.membership()
        self.now += 8
        self.message("009531")
        self.gate.receive([self.group_event(690, self.now), self.group_event(691, self.now, uid=52)])
        self.membership()
        self.gate.receive([self.group_event(692, self.now)])
        self.drain()
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [691])

    def test_only_target_group_and_unverified_sender_are_cleaned(self):
        self.membership(uid=52)
        self.message("009531", uid=52)
        self.api.calls.clear()
        self.now += 2
        # A different group can reuse a message ID. Only the current sender in this group matters.
        elsewhere = self.group_event(700, self.now)
        elsewhere["message"]["chat"]["id"] = -100222
        normal = self.group_event(700, self.now, uid=53, text="normal")
        normal["message"]["from"]["first_name"] = "<A&B>"
        reply = self.group_event(701, self.now, uid=52, reply_to_message={"from": {"id": USER}})
        forwarded = self.group_event(702, self.now, uid=53, forward_origin={"sender_user": {"id": USER}})
        ad = self.group_event(703, self.now, text="ad", reply_to_message=normal["message"])
        self.gate.receive([elsewhere, normal, reply, forwarded, ad])
        self.membership(actor=OWNER)
        self.gate.receive([self.group_event(704, self.now, uid=OWNER), self.group_event(705, self.now, uid=52),
                           self.group_event(706, self.now, photo=[{}])])
        self.drain()
        self.now += 600
        self.drain()
        self.assertEqual([p["user_id"] for p in self.api.params("banChatMember")], [USER])
        deletes = [p for p in self.api.params("deleteMessages") if max(p["message_ids"]) >= 700]
        self.assertEqual(deletes, [{"chat_id": GROUP, "message_ids": [703]}, {"chat_id": GROUP, "message_ids": [706]}])
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages ORDER BY mid")],
                         [700, 701, 702, 704, 705])

    def test_leave_notice_stops_pending_and_keeps_late_cleanup(self):
        self.membership()
        self.now += 6
        self.gate.receive([
            self.group_event(560, self.now), self.group_event(561, self.now, left_chat_member={"id": USER}),
            self.group_event(562, self.now + 1),
        ])
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.gate.receive([self.group_event(559, NOW + 3)])
        self.drain()
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [562])

    def test_manual_ban_in_backlog_still_removes_ad_without_sending_a_stale_reminder(self):
        join = self.join_event(1, USER)
        self.seq = 1
        ad = self.group_event(530, text="ad")
        ban = self.join_event(3, USER)
        ban["chat_member"]["old_chat_member"]["status"] = "member"
        ban["chat_member"]["new_chat_member"]["status"] = "kicked"
        ban["chat_member"]["from"] = {"id": OWNER}
        ban["chat_member"]["date"] += 10
        self.now += 11
        self.gate.receive([join, ad, ban])
        self.drain()
        self.assertEqual(self.api.calls, [("deleteMessages", {"chat_id": GROUP, "message_ids": [530]})])
        self.assertIsNone(self.gate.pending(USER))
        self.seq = ban["update_id"]
        self.gate.receive([self.group_event(529, NOW - 1, entities=[{"type": "url"}])])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages")[-1]["message_ids"], [529])

    def test_early_flood_across_batches_and_restart_only_deletes_this_members_new_messages(self):
        self.gate.receive([
            self.group_event(40, NOW - 1, text="earlier"),
            self.group_event(41, uid=52, text="unrelated"),
            self.group_event(42, new_chat_members=[{"id": USER}]),
            self.group_event(43, sender_chat={"id": -99}),
        ])
        for start in (1000, 1100, 1200):
            self.gate.receive([self.group_event(i, photo=[{"file_id": "no-body-stored"}])
                               for i in range(start, min(1251, start + 100))])
        self.assertNotIn("no-body-stored", str(list(self.db.iterdump())))
        self.assertFalse(self.api.params("deleteMessages"))
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.membership()
        batches = self.api.params("deleteMessages")
        self.assertEqual([len(row["message_ids"]) for row in batches], [100, 100, 51])
        self.assertTrue(all(row["chat_id"] == GROUP for row in batches))
        self.assertEqual([i for row in batches for i in row["message_ids"]], list(range(1000, 1251)))
        self.now += 86401
        self.gate.prune()
        self.assertEqual(self.db.execute("SELECT count(*) FROM group_messages").fetchone()[0], 0)

    def test_verification_boundary_delayed_edits_and_rejoin(self):
        self.membership()
        self.now += 8
        before = self.group_event(800, self.now)
        self.seq += 1
        answer = {"update_id": self.seq, "message": {
            "from": {"id": USER, "is_bot": False, "first_name": "Tester"},
            "date": self.now, "chat": {"id": USER, "type": "private"}, "message_id": 7, "text": "009531",
        }}
        self.gate.receive([before, answer, self.group_event(801, self.now, text="verified")])
        self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        edit = self.group_event(802, NOW + 4, caption="edited")
        edit["edited_message"] = edit.pop("message")
        self.gate.receive([edit, self.group_event(803, NOW + 5), self.group_event(804, NOW + 9)])
        self.drain()
        self.now += 10
        self.membership()
        self.gate.receive([self.group_event(805, self.now, sticker={}), self.group_event(806, NOW + 12)])
        self.drain()
        deleted = [mid for p in self.api.params("deleteMessages") for mid in p["message_ids"] if mid >= 800]
        self.assertEqual(deleted, [800, 802, 803, 805])

    def test_failed_deletion_survives_leave_restart_and_rate_limit(self):
        self.membership()
        self.gate.receive([self.group_event(800, NOW)])
        with patch.object(self.gate, "api", side_effect=TelegramError("slow down", 429, 17)):
            with self.assertLogs(level="WARNING"):
                asyncio.run(self.gate.flush())
        self.now += 1
        self.membership("restricted", "left")
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.now += 15
        self.gate.receive([self.group_event(801, NOW)])
        self.drain()
        self.assertFalse(any(i >= 800 for p in self.api.params("deleteMessages") for i in p["message_ids"]))
        self.now += 1
        with patch.object(self.gate, "api", side_effect=TelegramError("network")):
            with self.assertLogs(level="WARNING"):
                asyncio.run(self.gate.flush())
        self.now += 3
        self.drain()
        self.assertEqual(sorted(self.api.params("deleteMessages")[-1]["message_ids"]), [800, 801])
        self.assertFalse(self.db.execute("SELECT * FROM group_messages").fetchall())

    def test_deletion_bad_message_does_not_block_others(self):
        self.membership()
        self.gate.receive([self.group_event(i) for i in range(700, 709)])

        def reject_one(method, **params):
            if 705 in params["message_ids"]:
                raise TelegramError("not deletable", 400)
            return self.api(method, **params)

        with patch.object(self.gate, "api", side_effect=reject_one), self.assertLogs(level="WARNING"):
            asyncio.run(self.gate.flush())
        self.assertEqual([i for p in self.api.params("deleteMessages") for i in p["message_ids"]],
                         [700, 701, 702, 703, 704, 706, 707, 708])

    def test_leave_before_mute_still_cleans_ads(self):
        self.gate.receive([self.group_event(500)])
        with patch.object(self.gate, "api", side_effect=TelegramError("user gone", 400)):
            with self.assertLogs(level="WARNING"):
                self.seq += 1
                self.gate.receive([self.join_event(self.seq, USER)])
                asyncio.run(self.gate.handle(USER))
        self.gate.receive([self.group_event(501)])
        self.drain()
        self.assertEqual(self.api.params("deleteMessages"), [{"chat_id": GROUP, "message_ids": [500, 501]}])
        self.assertIsNone(self.gate.pending(USER))

    def test_rejected_mute_for_present_user_keeps_cleaning_until_verified(self):
        with patch.object(self.gate, "restrict", side_effect=TelegramError("rejected", 400)):
            with self.assertLogs(level="WARNING"):
                self.membership()
            self.assertIsNotNone(self.gate.pending(USER))
            self.now += 30
            self.gate.receive([self.group_event(550, self.now)])
            self.message("009531")
            self.gate.receive([self.group_event(551, self.now)])
            self.drain()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual([r[0] for r in self.db.execute("SELECT mid FROM group_messages")], [551])

    def test_rejected_mute_does_not_exempt_member_from_timeout_after_restart(self):
        with patch.object(self.gate, "restrict", side_effect=TelegramError("rejected", 400)):
            with self.assertLogs(level="WARNING"):
                self.membership()
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.now += 600
        self.drain()
        self.assertEqual(self.api.params("banChatMember"), [
            {"chat_id": GROUP, "user_id": USER, "until_date": NOW + 900}])
        self.assertIsNone(self.gate.pending(USER))

    def join_event(self, seq, uid):
        user = {"id": uid, "first_name": "Tester", "is_bot": False}
        return {"update_id": seq, "chat_member": {
            "chat": {"id": GROUP}, "date": NOW, "from": user,
            "old_chat_member": {"status": "left", "user": user},
            "new_chat_member": {"status": "member", "user": user},
        }}

    def test_polling_mutes_and_deletes_continue_while_first_mute_and_reminders_block(self):
        first_started = threading.Event()
        reminders_started = threading.Event()
        muted = threading.Event()
        deleted = threading.Event()
        release = threading.Event()
        timed_out = threading.Event()
        offsets = []
        lock = threading.Lock()
        other_mutes = set()

        def api(method, **params):
            if method == "getUpdates":
                offsets.append(params["offset"])
                if len(offsets) == 1:
                    return [self.join_event(1, USER)]
                if len(offsets) == 2:
                    if not first_started.wait(2):
                        timed_out.set()
                    muted_update = self.join_event(2, USER)
                    muted_update["chat_member"]["old_chat_member"]["status"] = "member"
                    muted_update["chat_member"]["new_chat_member"].update(status="restricted", is_member=True)
                    self.seq = 2
                    return [muted_update, self.group_event(1001)] + [
                        self.join_event(i, i + 100) for i in range(4, 14)]
                for event in (reminders_started, muted, deleted):
                    if not event.wait(2):
                        timed_out.set()
                release.set()
                raise TelegramError("end test", 409)
            if method == "restrictChatMember":
                if params["user_id"] == USER:
                    first_started.set()
                    if not release.wait(5):
                        timed_out.set()
                else:
                    with lock:
                        other_mutes.add(params["user_id"])
                        if len(other_mutes) == 10:
                            muted.set()
            elif method == "sendMessage":
                reminders_started.set()
                if not release.wait(5):
                    timed_out.set()
            elif method == "deleteMessages" and params["message_ids"] == [1001]:
                deleted.set()
            return self.api(method, **params)

        self.gate.api = api
        with self.assertRaisesRegex(TelegramError, "end test"):
            asyncio.run(serve(self.gate))
        self.assertEqual(offsets, [0, 2, 14])
        self.assertFalse(timed_out.is_set())
        self.assertEqual(other_mutes, set(range(104, 114)))
        self.assertTrue(deleted.is_set())

    def test_restart_drains_backlog_before_expiring_a_timely_reply(self):
        self.membership()
        self.now += 601
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.assertFalse(self.gate.ready())
        self.gate.receive([self.group_event(i, uid=52) for i in range(600, 700)])
        self.assertFalse(self.gate.ready())
        self.update(message={
            "chat": {"id": USER, "type": "private"}, "from": {"id": USER, "first_name": "A", "is_bot": False},
            "date": NOW + 599, "message_id": 800, "text": "009531",
        })
        self.assertIsNone(self.gate.pending(USER))
        self.assertFalse(self.api.params("unbanChatMember"))
        self.assertFalse(self.api.params("banChatMember"))
        self.assertTrue(self.api.params("restrictChatMember")[-1]["permissions"]["can_send_messages"])

    def test_polling_until_timeout(self):
        calls = []
        expired = threading.Event()

        def api(method, **params):
            if method == "getUpdates":
                calls.append(params)
                if len(calls) == 1:
                    self.now += params["timeout"]
                    return []
                expired.wait(2)
                raise TelegramError("stop polling", 409)
            result = self.api(method, **params)
            if method == "banChatMember":
                expired.set()
            return result

        self.membership()
        self.now += 598
        self.gate.api = api
        with self.assertRaisesRegex(TelegramError, "stop polling"):
            asyncio.run(serve(self.gate))
        self.assertEqual(calls[0], {"allowed_updates": ["chat_member", "message", "edited_message", "callback_query"],
                                    "offset": 2, "timeout": 2})
        self.assertTrue(expired.is_set())

    def test_rejected_member_does_not_block_joins_but_network_errors_retry(self):
        with patch.object(self.gate, "api", side_effect=TelegramError("user not found", 400)):
            with self.assertLogs(level="WARNING"):
                self.membership()
        self.assertIsNone(self.gate.pending(USER))
        self.assertEqual(self.db.execute("SELECT next_update FROM settings").fetchone()[0], 2)
        with patch.object(self.gate, "api", side_effect=TelegramError("timeout")):
            with self.assertRaises(TelegramError):
                self.membership(uid=52)
        self.assertEqual(self.db.execute("SELECT next_update FROM settings").fetchone()[0], 3)
        self.assertEqual(self.gate.ready(), {52})
        challenge = self.gate.pending(52)["challenge"]
        self.gate = Gate(self.db, self.api, GROUP, "TestBot", KEY)
        self.drain()
        self.assertFalse(self.gate.ready())
        self.assertEqual(self.gate.pending(52)["challenge"], challenge)
        self.assertIsNotNone(self.gate.pending(52))


class BinaryConfigTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.directory = Path(temp.name)
        self.config = self.directory / "config.ini"
        for setting in (
            patch("sys.frozen", True, create=True),
            patch("sys.executable", str(self.directory / "tcqt-gate")),
            patch("sys.argv", ["tcqt-gate"]),
            patch.dict(os.environ, {}, clear=True),
            patch("bot.getproxies", return_value={}),
            patch("bot.proxy_bypass", return_value=False),
        ):
            setting.start()
            self.addCleanup(setting.stop)

    @patch("bot.Telegram")
    def test_missing_incomplete_and_malformed_config_fail_before_network(self, telegram):
        with self.assertRaisesRegex(SystemExit, "config.ini"):
            main()
        for data, message in [
            ("[telegram]\nbot_token =\n", "bot_token"),
            ("[telegram]\nbot_token = test\ngroup = bad\n", "group"),
            ("[telegram]\nbot_token = test\ngroup = @astcqt\ngroup_key = 123", "group_key"),
            ("[telegram]\ninvalid secret line", "config.ini"),
        ]:
            self.config.write_text(data, encoding="utf-8")
            with self.assertRaisesRegex(SystemExit, message) as error:
                main()
            self.assertNotIn("secret line", str(error.exception))
        telegram.assert_not_called()

    @patch("bot.serve")
    @patch("bot.Telegram")
    def test_group_username_and_database_beside_executable(self, telegram, serve):
        self.config.write_text(
            f"[telegram]\nbot_token = test\ngroup = @astcqt\ngroup_key = {KEY.hex()}\n",
            encoding="utf-8-sig",
        )
        api = telegram.return_value
        api.side_effect = [{"username": "TestBot", "id": 77}, {"id": GROUP, "type": "supergroup"},
                           {"can_delete_messages": True, "can_restrict_members": True}]
        main()
        gate = serve.call_args.args[0]
        self.addCleanup(gate.db.close)
        telegram.assert_called_once_with("test", "")
        self.assertEqual(api.call_args_list[1].kwargs["chat_id"], "@astcqt")
        self.assertEqual(gate.chat, GROUP)
        self.assertEqual(gate.key, KEY)
        self.assertTrue((self.directory / f"tcqt-{GROUP}.sqlite3").exists())

    @patch("sys.argv", ["tcqt-gate", "--check"])
    @patch("builtins.print")
    @patch("bot.Telegram")
    def test_check_numeric_group_without_writes_or_polling(self, telegram, output):
        self.config.write_text(
            f"[telegram]\nbot_token = test\ngroup = {GROUP}\ngroup_key = {KEY.hex()}\n",
            encoding="utf-8",
        )
        api = telegram.return_value
        api.side_effect = [{"username": "TestBot", "id": 77}, {"id": GROUP, "type": "supergroup", "title": "TCQT"},
                           {"can_delete_messages": True, "can_restrict_members": True}]
        main()
        self.assertEqual([call.args[0] for call in api.call_args_list], ["getMe", "getChat", "getChatMember"])
        self.assertEqual(api.call_args_list[1].kwargs["chat_id"], GROUP)
        self.assertIn(str(GROUP), output.call_args.args[0])
        self.assertEqual(list(self.directory.iterdir()), [self.config])

    @patch("bot.Telegram")
    @patch("bot.getproxies")
    def test_proxy_setting_overrides_system_proxy_even_when_blank(self, proxies, telegram):
        system = "http://localhost:8080"
        proxies.return_value = {"https": system}
        custom = "s5://a:b%40c@localhost:1080"
        telegram.side_effect = StopIteration
        for setting, expected in (("", system), ("http_proxy =", ""), (f"http_proxy = {custom}", custom)):
            self.config.write_text(
                f"[telegram]\ngroup = @astcqt\ngroup_key = {KEY.hex()}\n{setting}\nbot_token = test\n",
                encoding="utf-8",
            )
            with self.assertRaises(StopIteration):
                main()
            telegram.assert_called_with("test", expected)


class ApiTest(unittest.TestCase):
    def test_proxy_address_and_auth(self):
        http = Telegram("test", "http://a:b%40c@127.0.0.1:7890").http
        self.assertIsInstance(http, urllib3.ProxyManager)
        self.assertEqual(http.proxy.host, "127.0.0.1")
        self.assertEqual(http.proxy.port, 7890)
        self.assertEqual(http.proxy_headers, urllib3.make_headers(proxy_basic_auth="a:b@c"))
        for scheme in ("s5", "socks5", "socks5h"):
            socks = Telegram("test", f"{scheme}://127.0.0.1:1080").http
            self.assertIsInstance(socks, SOCKSProxyManager)
            self.assertEqual(socks.proxy_url, "socks5h://127.0.0.1:1080")

    def test_invalid_proxy_rejected_without_echoing_credentials(self):
        for proxy in ("localhost:7890", "s5://localhost:0", "http://:7890", "socks5://localhost",
                      "http://user:private@host:65536", "ftp://localhost:1234", "http://host:80/path"):
            with self.assertRaisesRegex(SystemExit, "http_proxy") as error:
                Telegram("test", proxy)
            self.assertNotIn("private", str(error.exception))

    @patch("urllib3.PoolManager.request")
    def test_expiry_clock_uses_telegram_date_and_monotonic_elapsed(self, request):
        request.return_value = urllib3.HTTPResponse(
            body=b'{"ok":true,"result":{"id":123}}', headers={"Date": formatdate(NOW, usegmt=True)},
        )
        api = Telegram("test")
        with patch("time.monotonic", side_effect=[10, 11, 610]), patch("time.time", return_value=0):
            api("getMe")
            self.assertEqual(api.now(), NOW + 1)
            self.assertEqual(api.now(), NOW + 600)

    @patch("urllib3.PoolManager.request")
    def test_rate_limit(self, request):
        payload = {"ok": False, "error_code": 429, "description": "Too Many Requests",
                   "parameters": {"retry_after": 17}}
        request.return_value = urllib3.HTTPResponse(status=429, body=json.dumps(payload).encode())
        with self.assertRaises(TelegramError) as result:
            Telegram("test")("getUpdates", timeout=20)
        self.assertEqual(result.exception.delay, 17)
        self.assertEqual(request.call_args.kwargs["timeout"].read_timeout, 30)
        self.assertFalse(request.call_args.kwargs["retries"])
        self.assertFalse(request.call_args.kwargs["redirect"])

    @patch("urllib3.ProxyManager.request", side_effect=urllib3.exceptions.ProxyError("private", OSError()))
    def test_proxy_error_does_not_leak_or_fall_back_to_direct(self, request):
        with patch("urllib3.PoolManager.request") as direct, self.assertRaises(TelegramError) as error:
            Telegram("test", "http://localhost:8080")("getMe")
        self.assertEqual(str(error.exception), "getMe: ProxyError")
        request.assert_called_once()
        direct.assert_not_called()

    @patch.dict(os.environ, {"TCQT_BOT_TOKEN": "test", "TCQT_GROUP_ID": ""})
    @patch("sys.argv", ["bot.py", "--setup"])
    @patch("builtins.print")
    @patch("bot.Telegram")
    def test_setup_requests_only_two_rights_and_implied_manage_chat(self, telegram, _print):
        api = telegram.return_value
        api.side_effect = [{"username": "TestBot"}, True, {"title": "TCQT", "id": GROUP}]
        main()
        rights = api.call_args_list[1].kwargs["rights"]
        self.assertEqual({key for key, value in rights.items() if value},
                         {"can_restrict_members", "can_delete_messages", "can_manage_chat"})

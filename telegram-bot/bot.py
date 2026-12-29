"""TCQT Telegram 超级群入群验证。启动时读取程序同目录的 config.ini。"""

import argparse
import asyncio
from concurrent.futures import ThreadPoolExecutor
import configparser
from email.utils import parsedate_to_datetime
import logging
import os
from pathlib import Path
import re
import sqlite3
import sys
import time
from urllib.parse import unquote, urlsplit
from urllib.request import getproxies, proxy_bypass

import urllib3
from urllib3.contrib.socks import SOCKSProxyManager

from gate import Gate, TelegramError


class Telegram:
    def __init__(self, token, http_proxy=""):
        self.url = f"https://api.telegram.org/bot{token}/"
        self.epoch = None
        if not http_proxy:
            self.http = urllib3.PoolManager(maxsize=10)
            return

        try:
            proxy = urlsplit(http_proxy)
            if (not proxy.hostname or not proxy.port or proxy.path not in ("", "/")
                    or proxy.query or proxy.fragment or any(c.isspace() for c in http_proxy)):
                raise ValueError
            address = proxy.netloc.rsplit("@", 1)[-1]
            user = unquote(proxy.username or "")
            secret = unquote(proxy.password or "")
            if proxy.scheme in ("http", "https"):
                headers = urllib3.make_headers(proxy_basic_auth=f"{user}:{secret}") if user else {}
                self.http = urllib3.ProxyManager(f"{proxy.scheme}://{address}", proxy_headers=headers, maxsize=10)
            elif proxy.scheme in ("socks5", "socks5h", "s5"):
                # Resolve api.telegram.org at the proxy, including for the short aliases.
                self.http = SOCKSProxyManager(f"socks5h://{address}", maxsize=10, username=user, password=secret)
            else:
                raise ValueError
        except (ValueError, urllib3.exceptions.HTTPError):
            raise SystemExit("http_proxy 格式错误，请填写 http://主机:端口 或 socks5://主机:端口") from None

    def now(self):
        return int(self.epoch + time.monotonic())

    def __call__(self, method, **params):
        try:
            response = self.http.request(
                "POST", self.url + method, json=params, retries=False, redirect=False,
                timeout=urllib3.Timeout(connect=10, read=params.get("timeout", 0) + 10),
            )
            body = response.json()
            if body["ok"] and method == "getMe":
                # Align expiry and Telegram's absolute ban dates once, then count elapsed seconds.
                date = response.headers.get("Date")
                if date:
                    self.epoch = parsedate_to_datetime(date).timestamp() - time.monotonic()
                else:
                    logging.warning("Telegram 未返回 Date，超时与冷静期将按启动时的系统时间计时")
                    self.epoch = time.time() - time.monotonic()
        except (OSError, urllib3.exceptions.HTTPError, ValueError) as error:
            # Request URLs and proxy errors can contain credentials.
            raise TelegramError(f"{method}: {type(error).__name__}") from None
        if not body["ok"]:
            raise TelegramError(f"{method}: {body['description']}", body["error_code"],
                                body.get("parameters", {}).get("retry_after", 3))
        return body["result"]


async def serve(bot):
    # SQLite stays on this event loop. Only blocking HTTPS calls run in workers.
    asyncio.get_running_loop().set_default_executor(ThreadPoolExecutor(max_workers=10))
    changed = asyncio.Event()
    active = {}

    async def poll():
        while True:
            deadline = bot.db.execute(
                "SELECT min(deadline) FROM pending WHERE deadline > ?", (bot.polled_until,)
            ).fetchone()[0]
            wait = 25 if deadline is None else max(0, min(25, deadline - bot.now()))
            offset = bot.db.execute("SELECT next_update FROM settings").fetchone()[0]
            try:
                updates = await asyncio.to_thread(
                    bot.api, "getUpdates", offset=offset, timeout=wait,
                    allowed_updates=["chat_member", "message", "edited_message", "callback_query"],
                )
            except TelegramError as error:
                if error.code in (401, 409):
                    raise
                logging.warning("%s，%s 秒后重试", error, error.delay)
                await asyncio.sleep(error.delay)
                continue
            bot.receive(updates)
            changed.set()

    async def clean():
        while True:
            await bot.flush()
            due = bot.db.execute("SELECT min(due) FROM group_messages WHERE due IS NOT NULL").fetchone()[0]
            delay = None if due is None else max(0, due - bot.now())
            try:
                await asyncio.wait_for(bot.cleanup.wait(), delay)
            except asyncio.TimeoutError:
                pass

    async def member(uid):
        try:
            await bot.handle(uid)
        except TelegramError as error:
            if error.code in (401, 409):
                raise
            logging.warning("%s，%s 秒后重试", error, error.delay)
            await asyncio.sleep(error.delay)

    async def dispatch():
        prune_at = 0
        while True:
            changed.clear()
            for uid in list(active):
                if active[uid].done():
                    active.pop(uid).result()
            if bot.now() >= prune_at:
                bot.prune()
                prune_at = bot.now() + 600
            for uid in bot.ready() - active.keys():
                task = asyncio.create_task(member(uid))
                active[uid] = task
                task.add_done_callback(lambda _: changed.set())
            await changed.wait()

    await asyncio.gather(poll(), dispatch(), clean(), bot.register_menus())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--setup", action="store_true", help="设置群管理权限建议并查询超级群 ID")
    mode.add_argument("--check", action="store_true", help="检查配置、机器人和群管理权限后退出")
    args = parser.parse_args()
    frozen = getattr(sys, "frozen", False)
    directory = Path(sys.executable if frozen else __file__).resolve().parent
    config = directory / "config.ini"
    if frozen or config.exists():
        ini = configparser.ConfigParser(interpolation=None)
        try:
            with config.open(encoding="utf-8-sig") as stream:
                ini.read_file(stream)
            section = ini["telegram"]
            http_proxy = section.get("http_proxy")
            token = section.get("bot_token", "")
            group = section.get("group", "")
            key = section.get("group_key", "")
        except (OSError, UnicodeError, configparser.Error, KeyError):
            raise SystemExit(f"无法读取 {config}，请检查文件权限、INI 格式和 [telegram] 配置段") from None
        if not token:
            raise SystemExit(f"请在 {config} 的 [telegram] 下填写 bot_token")
        data_dir = directory
    else:
        # Existing source-based systemd installations use an EnvironmentFile and WorkingDirectory.
        token = os.getenv("TCQT_BOT_TOKEN", "").strip()
        if not token:
            raise SystemExit("请设置 TCQT_BOT_TOKEN")
        group = os.getenv("TCQT_GROUP_ID", "").strip()
        http_proxy = os.getenv("TCQT_HTTP_PROXY")
        key = os.getenv("TCQT_GROUP_KEY", "").strip()
        key_file = directory / "group.key"
        if not key and key_file.exists():
            key = key_file.read_text(encoding="ascii").strip()
        data_dir = Path.cwd()
    if args.setup and not group:
        group = "@astcqt"
    if not re.fullmatch(r"-[0-9]+|@[A-Za-z0-9_]+", group):
        raise SystemExit("请将 group 或 TCQT_GROUP_ID 设为超级群的数字 ID 或 @群用户名")
    if not args.setup and not re.fullmatch("[0-9a-fA-F]{64}", key):
        raise SystemExit("请提供与模块一致的 64 位十六进制密钥（group_key 或 TCQT_GROUP_KEY）")

    # Older installations without a proxy setting used urllib.request's system proxy.
    if http_proxy is None and not proxy_bypass("api.telegram.org"):
        http_proxy = getproxies().get("https")
    api = Telegram(token, http_proxy or "")
    me = api("getMe")
    if args.setup:
        api("setMyDefaultAdministratorRights", for_channels=False, rights={
            "is_anonymous": False, "can_manage_chat": True,
            "can_delete_messages": True, "can_restrict_members": True,
            "can_manage_video_chats": False, "can_promote_members": False,
            "can_change_info": False, "can_invite_users": False, "can_post_stories": False,
            "can_edit_stories": False, "can_delete_stories": False, "can_send_welcome_messages": False,
        })
        print(f"@{me['username']} 的建议权限已设为封禁用户和删除消息。")

    target = api("getChat", chat_id=group if group.startswith("@") else int(group))
    chat = target["id"]
    if args.setup:
        print(f"{target['title']}  TCQT_GROUP_ID={chat}")
        return

    if target["type"] != "supergroup":
        raise SystemExit("入群验证需要超级群")
    member = api("getChatMember", chat_id=chat, user_id=me["id"])
    if not (member.get("can_delete_messages") and member.get("can_restrict_members")):
        raise SystemExit("请授予机器人封禁用户和删除消息两项管理权限")
    if args.check:
        print(f"@{me['username']} 已连接 {target['title']}（{chat}），群管理权限正常。")
        return

    database = data_dir / os.getenv("TCQT_DATABASE", f"tcqt-{chat}.sqlite3")
    try:
        db = sqlite3.connect(database)
        gate = Gate(db, api, chat, me["username"], bytes.fromhex(key))
    except sqlite3.OperationalError as error:
        raise SystemExit(f"无法初始化数据库 {database}，请检查目录写入权限。{error}") from None
    logging.info("@%s 开始处理超级群 %s 的入群验证", me["username"], chat)
    asyncio.run(serve(gate))


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    try:
        main()
    except TelegramError as error:
        raise SystemExit(str(error)) from None

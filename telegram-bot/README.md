# TCQT 入群验证

一个机器人管理一个 Telegram 超级群。Linux 可执行文件内置 Python 运行环境和 SQLite，使用 [Bot API 长轮询](https://core.telegram.org/bots/api#getupdates)。服务器需要能通过 HTTPS 访问 `api.telegram.org`，无需开放入站端口。同一个 Bot Token 只能运行一个实例，请勿与频道发布程序或 Webhook 共用。

## Debian 13 x86_64 快速部署

1. 在 [@BotFather](https://t.me/BotFather) 发送 `/newbot` 创建机器人。将它加进目标超级群，设为管理员，只授予 **封禁用户** 和 **删除消息**。不用加入频道。
2. 将私有包上传到服务器的个人目录，用普通用户解压。包内只有可执行文件 `tcqt-gate` 和配置文件 `config.ini`。

```bash
cd ~
tar -xzf tcqt-gate-linux-x86_64-private.tar.gz
cd tcqt-gate
nano config.ini
```

3. 在 `bot_token` 等号后粘贴 BotFather 发来的完整 Token，无需引号。私有包已预填群名 `@astcqt` 和模块密钥 `group_key`。其他群可将 `group` 改为公开群用户名或带负号的群数字 ID。含密钥的压缩包和配置文件请勿公开。
4. 保存后运行以下命令。第一条只检查密钥格式、Telegram 连接、目标群和两项管理权限，不收取更新。核对输出的群名和 ID，再执行第二条启动机器人。

```bash
./tcqt-gate --check
./tcqt-gate
```

群主私聊机器人发送 `/status` 查看规则。前台运行时按 Ctrl+C 停止。程序始终读取可执行文件旁的 `config.ini`，修改后重启生效。首次运行会在同一目录生成 `tcqt-<群数字ID>.sqlite3`。升级时先停服，只替换可执行文件，保留配置和数据库。若从旧版 Python 服务迁移，请先停止旧服务并将原数据库从 `/var/lib/tcqt-gate/` 复制到新程序目录，确保运行用户有读写权限。

### 可选代理

编辑 `config.ini` 的 `[telegram]` 段，按需填写一行。旧版配置可直接添加该行。配置变更后先用 `./tcqt-gate --check` 检查，再重启机器人。

| 连接方式    | 配置                                   |
|-------------|----------------------------------------|
| 直连        | `http_proxy =`                         |
| HTTP        | `http_proxy = http://127.0.0.1:7890`   |
| SOCKS5      | `http_proxy = socks5://127.0.0.1:1080` |
| SOCKS5 简写 | `http_proxy = s5://127.0.0.1:1080`     |

端口按服务器实际设置填写。`127.0.0.1` 指运行机器人的服务器。代理需要认证时，在主机名前加 `用户名:密码@`，用户名或密码中的特殊字符要进行 URL 编码，例如 `@` 写作 `%40`。SOCKS5 的三种写法 `s5://`、`socks5://`、`socks5h://` 都由代理解析 Telegram 域名。

`--check`、`--setup`、收消息和群管理请求共用同一代理。显式配置代理后，连接失败不会改走直连。旧配置若缺少这一行，仍沿用系统 HTTPS 代理设置。使用 Python 源码且没有 `config.ini` 时，可在环境文件里设置 `TCQT_HTTP_PROXY`。

机器人通过 [getUpdates](https://core.telegram.org/bots/api#getupdates) 发起 HTTPS 长轮询。每轮最多等 25 秒，有更新就立即返回，临近验证截止时间会缩短等待。处理完更新就继续请求，尽量复用现有连接。代理的空闲超时建议设为 60 秒或更长。

### 可选的开机自启

以下命令适用于安装在 `~/tcqt-gate/` 的普通用户。先停止前台实例。最后一条允许该用户的服务在退出 SSH 后继续运行并在开机时启动。

```bash
mkdir -p ~/.config/systemd/user
cat > ~/.config/systemd/user/tcqt-gate.service <<'EOF'
[Unit]
Description=TCQT Telegram group verification

[Service]
ExecStart=%h/tcqt-gate/tcqt-gate
Restart=on-failure
RestartSec=10
UMask=0077

[Install]
WantedBy=default.target
EOF
systemctl --user daemon-reload
systemctl --user enable --now tcqt-gate
sudo loginctl enable-linger "$(id -un)"
```

查看服务日志用 `journalctl --user -u tcqt-gate -n 30 --no-pager`，修改配置后用 `systemctl --user restart tcqt-gate`。

### 从源码构建可执行文件

在 Linux 或 WSL 的项目根目录执行。构建机需要 Python 3.10+、venv 和 binutils，服务器无需安装 Python。

```bash
python3 -m venv build/tcqt-gate-venv
build/tcqt-gate-venv/bin/python -m pip install pyinstaller==6.22.3 -r telegram-bot/requirements.txt
build/tcqt-gate-venv/bin/python telegram-bot/build_linux.py --private
```

`build/outputs/` 下会生成单独的可执行文件和压缩包。`--private` 只将 `TCQT_GROUP_KEY` 或 `telegram-bot/group.key` 写入包内配置。省略该选项会生成密钥留空的普通包，使用时自行填写 `group_key`。两种方式都不会打包本机的 `config.ini` 或 Bot Token。

## 模块与密钥

- 两端读取相同的 32 字节随机密钥，保存为 64 个十六进制字符。模块构建优先使用环境变量 `TCQT_GROUP_KEY`，本地也可以直接使用此目录的 `group.key`。机器人支持相同的环境变量或脚本旁的同名文件。
- 已有 `group.key` 时直接使用并妥善备份。全新克隆没有密钥时，在仓库根目录运行一次 `python3 -c "import secrets; open('telegram-bot/group.key', 'x').write(secrets.token_hex(32))"`。此文件被 Git 忽略。不要使用 Bot Token、签名密钥或任何个人验证器密钥。
- 本地用项目的常规 Gradle 命令构建。GitHub Actions 发布需要在仓库的 **Settings → Secrets and variables → Actions** 添加同值的 `TCQT_GROUP_KEY`，然后重新构建。未提供密钥的构建仍可使用其他功能，验证码弹窗会说明未配置。更换密钥后需要同步更新服务器和分发的模块。
- 先分发 TCQT 4.1.0 r793 或更高版本再启用机器人。旧版每 30 秒刷新的验证码不能用于新版验证。

## 成员如何验证

1. 在电脑或手机上点击群内「私聊验证」，首次使用按「开始」，从机器人私聊中取得 **8 位挑战码**。
2. 在手机进入 **模块设置 → 关于 TCQT**，连续点击 5 次「构建时间」（每次间隔不超过 800 毫秒）。输入或粘贴挑战码，保留开头的零。
3. 将弹窗自动生成的 **6 位验证码** 私发给机器人。在电脑上可以直接照着手机输入。

每次入群由机器人随机分配一个当前待验证成员之间不重复的挑战码。验证记录绑定该群的 Telegram 用户 ID。重复打开私聊、输错、重启服务都保留原挑战码和截止时间。验证成功、离群、超时或次数用尽后结束本次验证，重进群会重新抽取挑战码。默认从入群起 600 秒内有效。

两端对挑战码的 8 个 ASCII 数字字符计算 HMAC-SHA256，按 [HOTP 动态截断](https://www.rfc-editor.org/rfc/rfc4226#section-5.3) 取 31 位非负整数，对 1000000 取余并左补零至 6 位。模块离线计算，无需校时。同一挑战码在相同密钥下的结果固定。

消息是否逾期及验证用时按 Telegram 的入群事件与私聊发送时间计算。机器人启动时用 Telegram HTTPS 响应的 Date 校准计时起点，之后用单调时钟处理主动超时和临时封禁。若缺少 Date 则使用启动时的系统时间并记录警告。服务器应保持校时以保证 HTTPS 正常。

**安全边界**　此验证用于提高批量入群成本。知道挑战码的人仍可请他人代算，六位答案也可能偶然相同。Bot Token 只保存在服务器。

## 直接运行 Python 源码

以下是保留的 Python 3.10+ 部署方式。已安装可执行文件的服务器可跳过本节。源码同目录存在 `config.ini` 时优先使用该文件，否则读取以下环境变量。

1. 在 [@BotFather](https://t.me/BotFather) 用 `/newbot` 创建机器人。把 `bot.py`、`gate.py`、`test_gate.py`、`requirements.txt`、`tcqt-gate.service` 和同一份 `group.key` 私下上传到服务器的个人目录。使用本地生成的私有源码包时，解压后进入 `telegram-bot` 目录即可。请勿将含密钥的压缩包放进公开 Release。
2. 在该目录用 Bash 执行以下命令。令牌在终端隐藏输入。保留当前终端，后续命令会用到该变量。

```bash
chmod 600 group.key
sudo apt install python3-urllib3 python3-socks  # Debian 13
python3 -B -m unittest -v
read -rsp 'Bot Token> ' TCQT_BOT_TOKEN
echo
export TCQT_BOT_TOKEN
python3 bot.py --setup
```

3. `--setup` 设置机器人希望获得的两项权限，默认查询项目群 `@astcqt` 的数字 ID。其他公开测试群可以运行 `TCQT_GROUP_ID=@你的测试群用户名 python3 bot.py --setup`。若查询失败，请先把机器人加进群再试。在超级群中将其设为管理员，只授予 **封禁用户** 和 **删除消息**。Telegram 自动隐含的 `can_manage_chat` 无须额外勾选。无需给频道授权。
4. 核对机器人输出的群名，输入带负号的数字 ID。以下命令使用 systemd 注册服务，机器人以动态分配的非 root 用户运行。设置、待验证记录和轮询进度存放在 `/var/lib/tcqt-gate/`，不要在升级时删除。

```bash
read -rp 'TCQT_GROUP_ID> ' TCQT_GROUP_ID
sudo install -d -m 755 /opt/tcqt-gate
sudo install -m 644 bot.py gate.py /opt/tcqt-gate/
sudo install -m 644 tcqt-gate.service /etc/systemd/system/
sudo install -m 600 /dev/null /etc/tcqt-gate.env
{
  printf 'TCQT_BOT_TOKEN=%s\n' "$TCQT_BOT_TOKEN"
  printf 'TCQT_GROUP_ID=%s\n' "$TCQT_GROUP_ID"
  printf 'TCQT_GROUP_KEY=%s\n' "$(cat group.key)"
} | sudo tee /etc/tcqt-gate.env >/dev/null
unset TCQT_BOT_TOKEN
sudo systemctl daemon-reload
sudo systemctl enable --now tcqt-gate
sudo journalctl -u tcqt-gate -n 30 --no-pager
```

5. 群主私聊机器人发送 `/status`。用测试账号入群，确认禁言、点击「私聊验证」并启动机器人、发送验证码、解禁、提示清理和用时公告。默认设置下，超时或三次输错后需等待 5 分钟才能重新申请入群。更新代码或环境文件后执行 `sudo systemctl restart tcqt-gate`。

如需前台运行，设置 `TCQT_BOT_TOKEN` 和数字形式的 `TCQT_GROUP_ID` 环境变量，在 `group.key` 所在目录执行 `python3 bot.py`。可以用 `TCQT_DATABASE` 指定 SQLite 路径。每个令牌只运行一个实例。

## 升级 Python 源码服务

沿用原来的密钥、环境文件和 SQLite 数据库。按上面的 systemd 方式安装过的服务，在新版部署包解压出的 `telegram-bot` 目录执行以下命令。

```bash
sudo apt install python3-urllib3 python3-socks  # Debian 13
python3 -B -m unittest -v
sudo install -m 644 bot.py gate.py /opt/tcqt-gate/
sudo systemctl restart tcqt-gate
sudo journalctl -u tcqt-gate -n 30 --no-pager
```

首次启动会为旧版尚未过期的待验证成员补发挑战码。原有群规则、截止时间、剩余次数和冷静期保留。未收到私聊的用户可再次点群内按钮或私聊发送 `/start`。

## 检查机器人响应

机器人每次正常启动时会向 Telegram 注册目标群的管理员命令菜单。群主和管理员在群里输入 `/` 即可选择 `/ping`（检查机器人响应），机器人会引用原消息回复 `Pong!`。

也可以在目标群或私聊中手动发送 `/ping`。群里有多个机器人时，使用 `@TestBot /ping` 或 `/ping@TestBot`，把 `TestBot` 换成机器人的实际用户名。发给其他机器人的命令会被忽略。

个人账号按目标群的当前身份检查，管理员无需封禁权限。匿名管理员以[本群身份发言](https://core.telegram.org/bots/api#message)时也能使用。普通成员和以频道身份发送的消息不会收到回复。

## 私聊命令

在私聊输入框键入 `/` 会弹出命令菜单。直接发送 `/` 或 `/help`，机器人会按你在目标群的当前身份回复命令用法，并刷新菜单。

- 所有人都可以用 `/start` 查看入群验证，用 `/help` 查看可用命令。
- 管理员还可以用 `/ping` 检查机器人响应。
- 群主可以使用以上命令和下表中的管理命令。

机器人启动时会同步群主和管理员的私聊菜单，收到身份变更时会更新相应菜单。首次私聊请先点「开始」。

### 群主管理命令

下列命令只接受群主私聊。每次操作都通过 [getChatMember](https://core.telegram.org/bots/api#getchatmember) 查询配置群的当前群主，普通管理员无权修改。规则变更只影响此后入群的成员，已开始的验证和冷静期继续执行。

| 命令                  | 用途                                                                 |
|-----------------------|----------------------------------------------------------------------|
| `/status`             | 查看开关、规则、待验证人数                                           |
| `/enable`、`/disable` | 开启或暂停新验证，默认开启                                           |
| `/timeout 600`        | 验证时限，30–86400 秒                                                |
| `/attempts 3`         | 每次入群的尝试次数，1–10 次                                          |
| `/cooldown 300`       | 验证超时、直接拒绝或用尽次数后的冷静期，60–86400 秒，设为 0 则只移出 |

## 群内验证按钮

新发出的验证提醒分两排显示「私聊验证」「直接通过」和「直接拒绝」「永久封禁」。所有人都能看到按钮。「私聊验证」打开与机器人的私聊。其余三项只允许群主或有[封禁成员权限](https://core.telegram.org/bots/api#chatmemberadministrator)的管理员操作。机器人每次都查询点击者的当前权限，结果只提示给点击者，并尝试私聊通知被处理的成员。

| 操作     | 结果                                                                                     |
|----------|------------------------------------------------------------------------------------------|
| 直接通过 | 结束验证并解除机器人的禁言，无需再提交验证码。                                           |
| 直接拒绝 | 移出成员，按其入群时的冷静期设置临时封禁。期间提前重进会再次被移出，期满可重新入群验证。 |
| 永久封禁 | 立即移出并在 Telegram 中永久封禁，除非有权限的管理人员手动解除。                         |

按钮仅对该群本次待验证的成员有效。验证结束后，旧提醒不能处理下一次入群。升级前发出的单按钮提醒仍可用于私聊验证。Telegram 在超级群执行[临时或永久封禁](https://core.telegram.org/bots/api#banchatmember)时会同时清除该账号的群消息，范围可能包含本次入群以前的发言。

## 验证流程

- 收到指定超级群的 `chat_member` 入群事件后，先记录待验证状态并调用 [restrictChatMember](https://core.telegram.org/bots/api#restrictchatmember) 禁言，再发验证提醒。群主和管理员免验证。最多同时处理 4 个成员管理请求，提醒、收取更新和清理群消息各自独立。同一成员的状态变更按 Telegram 更新顺序处理。
- 清理范围按目标群 ID 和实际发送者的 Telegram 用户 ID 确定。真人新成员验证前的正常发言也会删除。其他成员的同名账号、回复或转发不会因关联到待验证成员而被清理。
- 开启验证后，收到 `new_chat_members` 或 `chat_member` 就立即回查并清理新成员的群消息，包含纯文字、图片、贴纸、文件和编辑过的消息。删消息无需等待禁言成功或提醒送达。若只有群内入群通知，从通知的消息编号之后清理，持续到设定的验证时限。正式入群事件到达后持续清理至验证通过、离群、移出或管理员手动放行。
- 没有群内入群通知、近期也没有离群或验证结束记录时，额外回查入群事件前 15 秒内**该账号的全部消息**。若上次离群记录缺失，这段时间内的正常发言也可能被删。迟到的消息按原发送时间判断，与正确应答同一秒的消息按 Telegram 更新编号区分先后。退群重进时，已知退群前的正常发言会保留。若同时缺少退群记录和群内入群通知，重进当秒该账号的发言全部清理。
- 已收到退群或封禁更新时跳过尚未发送的入群提醒。若 Telegram 拒绝禁言并返回 400，机器人会查验成员状态。确认仍在群内的普通成员继续验证、清理消息和执行超时移出。
- SQLite 暂存群消息的发送者 ID、消息 ID、发送时间和更新编号，约 24 小时后清理。群消息正文、链接地址和媒体不入库。删除请求日志记录消息 ID 和批次中最早一条消息的等待秒数。成员变更、私聊验证和命令在处理完毕前暂存，轮询进度与待办一起写入。请保护好数据库，升级时原地保留。
- 调用 [deleteMessages](https://core.telegram.org/bots/api#deletemessages) 时每批最多 100 条，超出继续分批。网络中断或限流时保留待删编号并重试，重启或成员退群不会取消清理。Telegram 只保留[最近 24 小时的未收取更新](https://core.telegram.org/bots/api#getting-updates)，[删除时限为发送后 48 小时以内](https://core.telegram.org/bots/api#deletemessage)。机器人无法遍历群历史。未收到的消息、无法关联个人的匿名发言及 Telegram 拒绝删除的消息无法保证清除。
- 对于 Telegram 标记的 Bot，仅允许群主或管理员主动添加。机器人核对入群事件的操作者身份，其他来源直接移出，不拉黑。普通账号运行的自动化程序仍需完成验证，即便是管理员邀请的普通账号也一样。
- 在群内点名并附上[私聊按钮](https://core.telegram.org/bots/features#deep-linking)，同时尝试发送私聊指引。只授予上述两项权限时，[机器人无法主动联系从未启动过它的用户](https://core.telegram.org/bots#how-are-bots-different-from-users)。首次使用需点击按钮后按「开始」。群内不展示验证码，按私聊发送者的 Telegram ID 匹配记录。只有 6 位数字计入尝试次数。
- 验证结束后清理验证提示和群提醒。私聊验证成功时解除个人限制，清理私聊验证码，群内公布成员与用时。群内正常发言仍受群默认权限约束。
- 群内提醒显示该成员入群时的验证时限和冷静期。验证超时、管理员直接拒绝或次数用尽时，机器人通过 [banChatMember](https://core.telegram.org/bots/api#banchatmember) 设置封禁截止时间。冷静期从执行封禁时开始，默认 300 秒。Telegram 到期自动解封，即使机器人离线也可重新申请入群。提前进群会再次被移出。设为 0 时只移出，可立即重新申请。Telegram 会将小于 30 秒的封禁视为永久，因此可设置的非零冷静期从 60 秒起。
- Telegram 有[发送频率限制](https://core.telegram.org/bots/faq#my-bot-is-hitting-limits-how-do-i-avoid-this)。发送提醒和清理消息失败会记录日志，成员也可直接私聊机器人发送 `/start` 获取指引。未收到指引时先检查服务日志、机器人权限和是否存在其他实例。

package com.tencent.qqnt.kernel.nativeinterface;

public final class CoreInfo {
    public String uid = "";
    public long uin;
    public String nick = "";
    public String remark = "";

    public String getUid() {
        return uid;
    }

    public long getUin() {
        return uin;
    }

    public String getNick() {
        return nick;
    }

    public String getRemark() {
        return remark;
    }
}

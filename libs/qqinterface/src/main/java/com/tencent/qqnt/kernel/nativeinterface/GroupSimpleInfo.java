package com.tencent.qqnt.kernel.nativeinterface;

public final class GroupSimpleInfo {
    public long groupCode;
    public String groupName = "";
    public String remarkName = "";
    public GroupStatus groupStatus;

    public long getGroupCode() {
        return groupCode;
    }

    public String getGroupName() {
        return groupName;
    }

    public String getRemarkName() {
        return remarkName;
    }

    public GroupStatus getGroupStatus() {
        return groupStatus;
    }
}

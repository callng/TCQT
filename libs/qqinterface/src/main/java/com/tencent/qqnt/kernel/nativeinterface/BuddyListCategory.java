package com.tencent.qqnt.kernel.nativeinterface;

import java.util.ArrayList;

public final class BuddyListCategory {
    public ArrayList<String> buddyUids = new ArrayList<>();
    public int categoryId;
    public int categorySortId;
    public int categroyMbCount;
    public String categroyName = "";
    public int onlineCount;

    public ArrayList<String> getBuddyUids() {
        return buddyUids;
    }

    public int getCategoryId() {
        return categoryId;
    }

    public String getCategroyName() {
        return categroyName;
    }
}

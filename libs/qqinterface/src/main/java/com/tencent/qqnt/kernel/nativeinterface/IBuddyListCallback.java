package com.tencent.qqnt.kernel.nativeinterface;

import java.util.ArrayList;

public interface IBuddyListCallback {
    void onResult(int result, String errMsg, ArrayList<BuddyListCategory> categories);
}

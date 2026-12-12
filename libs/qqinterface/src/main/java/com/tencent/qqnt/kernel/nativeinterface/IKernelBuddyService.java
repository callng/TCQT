package com.tencent.qqnt.kernel.nativeinterface;

import java.util.ArrayList;

public interface IKernelBuddyService {
    ArrayList<BuddyListCategory> getBuddyListFromCache(String callFrom, BuddyListReqType reqType);
    void getBuddyListV2(String callFrom, boolean force, BuddyListReqType reqType, IBuddyListCallback callback);
    boolean hasBuddyList();
}

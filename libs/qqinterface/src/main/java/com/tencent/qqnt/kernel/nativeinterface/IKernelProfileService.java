package com.tencent.qqnt.kernel.nativeinterface;

import java.util.ArrayList;
import java.util.HashMap;

public interface IKernelProfileService {
    HashMap<String, CoreInfo> getCoreInfo(String callFrom, ArrayList<String> uids);
}

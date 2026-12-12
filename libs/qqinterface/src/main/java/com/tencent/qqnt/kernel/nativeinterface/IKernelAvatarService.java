package com.tencent.qqnt.kernel.nativeinterface;

public interface IKernelAvatarService {
    String getAvatarPath(String uid, AvatarSize size);
    String getGroupAvatarPath(long groupCode, AvatarSize size);
}

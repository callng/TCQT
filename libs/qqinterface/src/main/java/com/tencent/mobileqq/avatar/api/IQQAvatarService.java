package com.tencent.mobileqq.avatar.api;

import com.tencent.common.app.AppInterface;
import com.tencent.mobileqq.app.face.IFaceDecoder;
import mqq.app.api.IRuntimeService;

public interface IQQAvatarService extends IRuntimeService {
    IFaceDecoder getInstance(AppInterface app);
}

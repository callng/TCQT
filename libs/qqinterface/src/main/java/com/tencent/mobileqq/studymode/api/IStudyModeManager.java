package com.tencent.mobileqq.studymode.api;

import com.tencent.mobileqq.qroute.QRouteApi;

public interface IStudyModeManager extends QRouteApi {
    boolean getStudyModeSwitch();
}

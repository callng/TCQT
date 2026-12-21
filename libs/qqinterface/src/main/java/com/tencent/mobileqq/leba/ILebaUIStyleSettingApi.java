package com.tencent.mobileqq.leba;

import com.tencent.mobileqq.app.QBaseActivity;
import com.tencent.mobileqq.qroute.QRouteApi;

public interface ILebaUIStyleSettingApi extends QRouteApi {
    int getLebaStyleUserSetting();
    void openStyleSetting(QBaseActivity activity);
}

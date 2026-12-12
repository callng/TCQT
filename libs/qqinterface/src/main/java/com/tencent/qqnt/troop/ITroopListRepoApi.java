package com.tencent.qqnt.troop;

import com.tencent.mobileqq.data.troop.TroopInfo;
import com.tencent.mobileqq.qroute.QRouteApi;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface ITroopListRepoApi extends QRouteApi {
    void deleteTroopInCache(@NotNull String str);
    @NotNull
    List<TroopInfo> getJoinedTroopInfoFromCache();
    @NotNull
    List<TroopInfo> getSortedJoinedValidTroopInfoFromCache();
    @Nullable
    TroopInfo getTroopInfoFromCache(@Nullable String str);
}

package com.tencent.mobileqq.app.face;

import android.graphics.Bitmap;
import com.tencent.mobileqq.avatar.listener.DecodeTaskCompletionListener;

public interface IFaceDecoder {
    void destory();
    Bitmap getBitmapFromCache(int type, String uin);
    boolean isPausing();
    boolean requestDecodeFace(String uin, int type, boolean isNeedDownload);
    void resume();
    void setDecodeTaskCompletionListener(DecodeTaskCompletionListener listener);
}

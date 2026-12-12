package com.tencent.mobileqq.avatar.listener;

import android.graphics.Bitmap;

public interface DecodeTaskCompletionListener {
    void onDecodeTaskCompleted(int remainingTasks, int type, String uin, Bitmap avatar);
}

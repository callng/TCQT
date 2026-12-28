package com.owo233.tcqt.core.env

import com.owo233.tcqt.BuildConfig

import com.owo233.tcqt.data.BuildTime

object BuildWrapper {

    const val APPLICATION_ID = BuildConfig.APPLICATION_ID
    const val VERSION_CODE = BuildConfig.VERSION_CODE
    const val VERSION_NAME = BuildConfig.VERSION_NAME
    const val APP_NAME = BuildConfig.APP_NAME
    const val OPEN_ISSUES = BuildConfig.OPEN_ISSUES
    const val OPEN_SOURCE = BuildConfig.OPEN_SOURCE
    const val OPEN_UPDATES = BuildConfig.OPEN_UPDATES
    const val TG_CHANNEL = BuildConfig.TG_CHANNEL
    const val TG_GROUP = BuildConfig.TG_GROUP
    const val GROUP_CODE_KEY = BuildConfig.GROUP_CODE_KEY
}

object TCQTBuild {

    val DEBUG = BuildConfig.DEBUG
    const val BUILD_TIME = BuildTime.TIMESTAMP
    const val APP_ID = BuildWrapper.APPLICATION_ID
    const val APP_NAME = BuildWrapper.APP_NAME
    const val VER_CODE = BuildWrapper.VERSION_CODE
    const val VER_NAME = BuildWrapper.VERSION_NAME
    const val HOOK_TAG = APP_NAME
    const val TG_CHANNEL = BuildWrapper.TG_CHANNEL
    const val TG_GROUP = BuildWrapper.TG_GROUP
    const val GROUP_CODE_KEY = BuildWrapper.GROUP_CODE_KEY
    const val OPEN_ISSUES = BuildWrapper.OPEN_ISSUES
    const val OPEN_SOURCE = BuildWrapper.OPEN_SOURCE
    const val OPEN_UPDATES = BuildWrapper.OPEN_UPDATES

    val COPYRIGHT_YEAR: String by lazy {
        val startYear = 2025
        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        if (currentYear > startYear) "$startYear - $currentYear" else "$startYear"
    }
}

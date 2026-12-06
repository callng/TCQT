#include "zygisk/payload.h"

extern "C" JNIEXPORT jobject JNICALL
Java_PayloadClassLoaderRegression_buildLoader(JNIEnv *env, jclass, jstring apk,
                                              jstring native_dir) {
    const char *apk_chars = env->GetStringUTFChars(apk, nullptr);
    const std::string apk_path(apk_chars);
    env->ReleaseStringUTFChars(apk, apk_chars);
    const char *dir_chars = env->GetStringUTFChars(native_dir, nullptr);
    const std::string library_path(dir_chars);
    env->ReleaseStringUTFChars(native_dir, dir_chars);
    std::vector<std::vector<uint8_t>> dex;
    if (!tcqt::zygisk::read_dex_from_apk(env, apk_path, &dex)) return nullptr;
    return tcqt::zygisk::build_dex_classloader(env, dex, library_path);
}

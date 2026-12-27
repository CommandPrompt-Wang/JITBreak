#include <jni.h>
#include <stdlib.h>
#include <stdio.h>
#include <string.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/wait.h>

extern int cl_root_main(int argc, char **argv);

JNIEXPORT jboolean JNICALL
Java_moe_lovefirefly_jitbreak_NativeProbe_isKernelSuLoaded(JNIEnv *env, jclass clazz)
{
    (void) env;
    (void) clazz;
    FILE *f = fopen("/proc/modules", "r");
    if (!f) {
        return JNI_FALSE;
    }
    char line[512];
    jboolean found = JNI_FALSE;
    while (fgets(line, sizeof(line), f)) {
        if (strstr(line, "kernelsu")) {
            found = JNI_TRUE;
            break;
        }
    }
    fclose(f);
    return found;
}

JNIEXPORT jint JNICALL
Java_moe_lovefirefly_jitbreak_NativeProbe_runExploit(JNIEnv *env, jclass clazz,
                                                     jstring cert, jstring ko,
                                                     jstring ksud, jstring log,
                                                     jstring mgr_pkg, jstring mgr_len,
                                                     jstring mgr_sha)
{
    (void) clazz;
    const char *c = (*env)->GetStringUTFChars(env, cert, NULL);
    const char *k = (*env)->GetStringUTFChars(env, ko, NULL);
    const char *s = (*env)->GetStringUTFChars(env, ksud, NULL);
    const char *l = (*env)->GetStringUTFChars(env, log, NULL);

    if (c) setenv("JITBREAK_CERT", c, 1);
    if (k) setenv("JITBREAK_KO", k, 1);
    if (s) setenv("JITBREAK_KSUD", s, 1);
    if (mgr_pkg) {
        const char *p = (*env)->GetStringUTFChars(env, mgr_pkg, NULL);
        const char *n = mgr_len ? (*env)->GetStringUTFChars(env, mgr_len, NULL) : NULL;
        const char *h = mgr_sha ? (*env)->GetStringUTFChars(env, mgr_sha, NULL) : NULL;
        if (p) setenv("JITBREAK_MGR_PKG", p, 1);
        if (n) setenv("JITBREAK_MGR_CERT_LEN", n, 1);
        if (h) setenv("JITBREAK_MGR_CERT_SHA", h, 1);
        if (p) (*env)->ReleaseStringUTFChars(env, mgr_pkg, p);
        if (n) (*env)->ReleaseStringUTFChars(env, mgr_len, n);
        if (h) (*env)->ReleaseStringUTFChars(env, mgr_sha, h);
    }

    pid_t pid = fork();
    if (pid == 0) {
        if (l) {
            int fd = open(l, O_WRONLY | O_CREAT | O_TRUNC, 0644);
            if (fd >= 0) {
                dup2(fd, STDOUT_FILENO);
                dup2(fd, STDERR_FILENO);
                if (fd > 2) close(fd);
            }
        }
        setvbuf(stdout, NULL, _IONBF, 0);
        setvbuf(stderr, NULL, _IONBF, 0);
        char *argv[] = { "cl_root", NULL };
        int rc = cl_root_main(1, argv);
        const char *pkg = getenv("JITBREAK_MGR_PKG");
        const char *len = getenv("JITBREAK_MGR_CERT_LEN");
        const char *sha = getenv("JITBREAK_MGR_CERT_SHA");
        if (rc == 0 && pkg && len && sha && pkg[0]) {
            char cmd[1024];
            snprintf(cmd, sizeof(cmd),
                     "/data/adb/ksud manager add '%s' %s %s"
                     " && /data/adb/ksud manager set-enabled true",
                     pkg, len, sha);
            printf("manager register: %s\n", cmd);
            fflush(stdout);
            execl("/system/bin/sh", "sh", "-c", cmd, (char *) NULL);
            _exit(127);
        }
        _exit(rc);
    }

    if (c) (*env)->ReleaseStringUTFChars(env, cert, c);
    if (k) (*env)->ReleaseStringUTFChars(env, ko, k);
    if (s) (*env)->ReleaseStringUTFChars(env, ksud, s);
    if (l) (*env)->ReleaseStringUTFChars(env, log, l);
    return (jint) pid;
}

JNIEXPORT jint JNICALL
Java_moe_lovefirefly_jitbreak_NativeProbe_reapChild(JNIEnv *env, jclass clazz, jint pid)
{
    (void) env;
    (void) clazz;
    int status = 0;
    pid_t r = waitpid((pid_t) pid, &status, WNOHANG);
    if (r == 0) {
        return 0;
    }
    if (r == (pid_t) pid) {
        return 1;
    }
    return -1;
}

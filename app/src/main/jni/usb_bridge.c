#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <libusb.h>

static libusb_context *g_ctx = NULL;
static libusb_device_handle *g_handle = NULL;
static int g_claimed_interface = -1;

static void close_device(void) {
    if (g_handle != NULL) {
        if (g_claimed_interface >= 0) {
            libusb_release_interface(g_handle, g_claimed_interface);
            g_claimed_interface = -1;
        }
        libusb_close(g_handle);
        g_handle = NULL;
    }
    if (g_ctx != NULL) {
        libusb_exit(g_ctx);
        g_ctx = NULL;
    }
}

JNIEXPORT jstring JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeOpen(
        JNIEnv *env, jclass clazz, jint fd, jint interface_number) {
    (void) clazz;
    close_device();

    int rc = libusb_set_option(NULL, LIBUSB_OPTION_NO_DEVICE_DISCOVERY, NULL);
    if (rc != LIBUSB_SUCCESS) {
        char msg[160];
        snprintf(msg, sizeof(msg), "libusb_set_option failed: %s (%d)", libusb_error_name(rc), rc);
        return (*env)->NewStringUTF(env, msg);
    }

    rc = libusb_init(&g_ctx);
    if (rc != LIBUSB_SUCCESS) {
        char msg[160];
        snprintf(msg, sizeof(msg), "libusb_init failed: %s (%d)", libusb_error_name(rc), rc);
        close_device();
        return (*env)->NewStringUTF(env, msg);
    }

    rc = libusb_wrap_sys_device(g_ctx, (intptr_t) fd, &g_handle);
    if (rc != LIBUSB_SUCCESS || g_handle == NULL) {
        char msg[160];
        snprintf(msg, sizeof(msg), "libusb_wrap_sys_device failed: %s (%d)", libusb_error_name(rc), rc);
        close_device();
        return (*env)->NewStringUTF(env, msg);
    }

    struct libusb_device_descriptor desc;
    rc = libusb_get_device_descriptor(libusb_get_device(g_handle), &desc);
    if (rc != LIBUSB_SUCCESS) {
        char msg[160];
        snprintf(msg, sizeof(msg), "get_device_descriptor failed: %s (%d)", libusb_error_name(rc), rc);
        close_device();
        return (*env)->NewStringUTF(env, msg);
    }

    rc = libusb_claim_interface(g_handle, interface_number);
    if (rc != LIBUSB_SUCCESS) {
        char msg[192];
        snprintf(msg, sizeof(msg),
                 "libusb opened %04x:%04x but claim interface %d failed: %s (%d)",
                 desc.idVendor, desc.idProduct, interface_number, libusb_error_name(rc), rc);
        close_device();
        return (*env)->NewStringUTF(env, msg);
    }
    g_claimed_interface = interface_number;

    char msg[192];
    snprintf(msg, sizeof(msg),
             "libusb %s: wrapped Android FD; device %04x:%04x; interface %d claimed",
             LIBUSB_API_VERSION_STRING, desc.idVendor, desc.idProduct, interface_number);
    return (*env)->NewStringUTF(env, msg);
}

JNIEXPORT jbyteArray JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeBulkRead(
        JNIEnv *env, jclass clazz, jint endpoint, jint size, jint timeout_ms) {
    (void) clazz;
    if (g_handle == NULL) return NULL;
    if (size <= 0 || size > 65536) return NULL;

    unsigned char *buffer = (unsigned char *) malloc((size_t) size);
    if (buffer == NULL) return NULL;

    int transferred = 0;
    int rc = libusb_bulk_transfer(g_handle, (unsigned char) endpoint, buffer,
                                  size, &transferred, (unsigned int) timeout_ms);
    if (rc != LIBUSB_SUCCESS && rc != LIBUSB_ERROR_TIMEOUT) {
        free(buffer);
        return NULL;
    }

    jbyteArray result = (*env)->NewByteArray(env, transferred);
    if (result != NULL && transferred > 0) {
        (*env)->SetByteArrayRegion(env, result, 0, transferred, (const jbyte *) buffer);
    }
    free(buffer);
    return result;
}

JNIEXPORT void JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeClose(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    close_device();
}

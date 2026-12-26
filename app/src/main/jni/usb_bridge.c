#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <libusb.h>

static libusb_context *g_ctx = NULL;
static libusb_device_handle *g_handle = NULL;
static int g_claimed_interface = -1;
static char g_last_bulk_status[192] = "Bulk IN has not been tested";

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
    snprintf(g_last_bulk_status, sizeof(g_last_bulk_status), "Bulk IN has not been tested");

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
             "1.0.30", desc.idVendor, desc.idProduct, interface_number);
    return (*env)->NewStringUTF(env, msg);
}

JNIEXPORT jbyteArray JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeBulkRead(
        JNIEnv *env, jclass clazz, jint endpoint, jint size, jint timeout_ms) {
    (void) clazz;
    if (g_handle == NULL) {
        snprintf(g_last_bulk_status, sizeof(g_last_bulk_status), "Bulk IN failed: no open libusb handle");
        return NULL;
    }
    if (size <= 0 || size > 65536) {
        snprintf(g_last_bulk_status, sizeof(g_last_bulk_status), "Bulk IN failed: invalid buffer size %d", size);
        return NULL;
    }

    unsigned char *buffer = (unsigned char *) malloc((size_t) size);
    if (buffer == NULL) {
        snprintf(g_last_bulk_status, sizeof(g_last_bulk_status), "Bulk IN failed: out of memory");
        return NULL;
    }

    int transferred = 0;
    int rc = libusb_bulk_transfer(g_handle, (unsigned char) endpoint, buffer,
                                  size, &transferred, (unsigned int) timeout_ms);
    if (rc != LIBUSB_SUCCESS) {
        snprintf(g_last_bulk_status, sizeof(g_last_bulk_status),
                 "Bulk IN failed: %s (%d), transferred=%d, endpoint=0x%02x, timeout=%dms",
                 libusb_error_name(rc), rc, transferred, endpoint, timeout_ms);
        free(buffer);
        return NULL;
    }

    snprintf(g_last_bulk_status, sizeof(g_last_bulk_status),
             "Bulk IN success: transferred=%d, endpoint=0x%02x", transferred, endpoint);
    jbyteArray result = (*env)->NewByteArray(env, transferred);
    if (result != NULL && transferred > 0) {
        (*env)->SetByteArrayRegion(env, result, 0, transferred, (const jbyte *) buffer);
    }
    free(buffer);
    return result;
}


JNIEXPORT jbyteArray JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeControlRead(
        JNIEnv *env, jclass clazz, jint request_type, jint request, jint value,
        jint index, jint length, jint timeout_ms) {
    (void) clazz;
    if (g_handle == NULL || length <= 0 || length > 4096) {
        snprintf(g_last_bulk_status, sizeof(g_last_bulk_status), "Control IN failed: invalid handle or length");
        return NULL;
    }
    unsigned char *buffer = (unsigned char *) calloc((size_t) length, 1);
    if (buffer == NULL) {
        snprintf(g_last_bulk_status, sizeof(g_last_bulk_status), "Control IN failed: out of memory");
        return NULL;
    }
    int rc = libusb_control_transfer(g_handle, (uint8_t) request_type, (uint8_t) request,
                                     (uint16_t) value, (uint16_t) index, buffer,
                                     (uint16_t) length, (unsigned int) timeout_ms);
    if (rc < 0) {
        snprintf(g_last_bulk_status, sizeof(g_last_bulk_status),
                 "Control IN failed: %s (%d), req=0x%02x value=0x%04x",
                 libusb_error_name(rc), rc, request, value);
        free(buffer);
        return NULL;
    }
    snprintf(g_last_bulk_status, sizeof(g_last_bulk_status),
             "Control IN success: %d bytes, req=0x%02x value=0x%04x", rc, request, value);
    jbyteArray result = (*env)->NewByteArray(env, rc);
    if (result != NULL && rc > 0) {
        (*env)->SetByteArrayRegion(env, result, 0, rc, (const jbyte *) buffer);
    }
    free(buffer);
    return result;
}

JNIEXPORT jint JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeControlWrite(
        JNIEnv *env, jclass clazz, jint request_type, jint request, jint value,
        jint index, jbyteArray payload, jint timeout_ms) {
    (void) clazz;
    if (g_handle == NULL || payload == NULL) return LIBUSB_ERROR_NO_DEVICE;
    jsize length = (*env)->GetArrayLength(env, payload);
    if (length > 4096) return LIBUSB_ERROR_INVALID_PARAM;
    jbyte *bytes = (*env)->GetByteArrayElements(env, payload, NULL);
    if (bytes == NULL) return LIBUSB_ERROR_NO_MEM;
    int rc = libusb_control_transfer(g_handle, (uint8_t) request_type, (uint8_t) request,
                                     (uint16_t) value, (uint16_t) index,
                                     (unsigned char *) bytes, (uint16_t) length,
                                     (unsigned int) timeout_ms);
    (*env)->ReleaseByteArrayElements(env, payload, bytes, JNI_ABORT);
    snprintf(g_last_bulk_status, sizeof(g_last_bulk_status),
             "Control OUT %s: %d, req=0x%02x value=0x%04x",
             rc < 0 ? libusb_error_name(rc) : "success", rc, request, value);
    return rc;
}

JNIEXPORT jint JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeBulkWrite(
        JNIEnv *env, jclass clazz, jint endpoint, jbyteArray payload, jint timeout_ms) {
    (void) clazz;
    if (g_handle == NULL || payload == NULL) return LIBUSB_ERROR_NO_DEVICE;
    jsize length = (*env)->GetArrayLength(env, payload);
    if (length <= 0 || length > 65536) return LIBUSB_ERROR_INVALID_PARAM;
    jbyte *bytes = (*env)->GetByteArrayElements(env, payload, NULL);
    if (bytes == NULL) return LIBUSB_ERROR_NO_MEM;
    int transferred = 0;
    int rc = libusb_bulk_transfer(g_handle, (unsigned char) endpoint,
                                  (unsigned char *) bytes, length, &transferred,
                                  (unsigned int) timeout_ms);
    (*env)->ReleaseByteArrayElements(env, payload, bytes, JNI_ABORT);
    snprintf(g_last_bulk_status, sizeof(g_last_bulk_status),
             "Bulk OUT %s: rc=%d transferred=%d endpoint=0x%02x",
             rc < 0 ? libusb_error_name(rc) : "success", rc, transferred, endpoint);
    return rc < 0 ? rc : transferred;
}

JNIEXPORT jstring JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeLastBulkStatus(
        JNIEnv *env, jclass clazz) {
    (void) clazz;
    return (*env)->NewStringUTF(env, g_last_bulk_status);
}

JNIEXPORT void JNICALL
Java_com_wifit3_android_NativeUsbBridge_nativeClose(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    close_device();
}

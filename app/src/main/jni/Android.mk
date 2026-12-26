APP_LOCAL_PATH := $(call my-dir)
LIBUSB_ROOT := $(APP_LOCAL_PATH)/../../../../third_party/libusb

include $(LIBUSB_ROOT)/android/jni/libusb.mk

LOCAL_PATH := $(APP_LOCAL_PATH)
include $(CLEAR_VARS)
LOCAL_MODULE := wifit3usb
LOCAL_SRC_FILES := usb_bridge.c
LOCAL_C_INCLUDES := $(LIBUSB_ROOT)/libusb
LOCAL_SHARED_LIBRARIES := libusb1.0
LOCAL_LDLIBS := -llog
LOCAL_CFLAGS := -Wall -Wextra
include $(BUILD_SHARED_LIBRARY)

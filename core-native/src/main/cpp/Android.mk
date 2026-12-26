BZIP_CPP_DIR := $(call my-dir)

include $(BZIP_CPP_DIR)/third_party/7zip/Android.mk

LOCAL_PATH := $(BZIP_CPP_DIR)
include $(CLEAR_VARS)
LOCAL_MODULE := bzip_core
LOCAL_SRC_FILES := \
    bzip_streams.cpp \
    archive_engine.cpp \
    archive_writer.cpp \
    jni_bridge.cpp

LOCAL_C_INCLUDES := \
    $(LOCAL_PATH)/third_party/7zip/CPP \
    $(LOCAL_PATH)/third_party/7zip/C

LOCAL_CPPFLAGS := -std=c++17 -fexceptions -O2 -DNDEBUG \
    -D_FILE_OFFSET_BITS=64 -D_LARGEFILE_SOURCE -DZ7_AFFINITY_DISABLE \
    -Wno-unused-parameter -Wno-non-virtual-dtor

LOCAL_WHOLE_STATIC_LIBRARIES := 7z_core
LOCAL_SHORT_COMMANDS := true
LOCAL_LDLIBS := -llog
LOCAL_LDFLAGS := -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)
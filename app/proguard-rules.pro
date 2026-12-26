# Keep JNI bindings and native callback/data classes
-keep class ir.brouzb.bzip.engine.NativeBridge { *; }
-keep class ir.brouzb.bzip.engine.NativeListResult { *; }
-keep class ir.brouzb.bzip.engine.NativeOpResult { *; }
-keep class ir.brouzb.bzip.engine.NativeProgressCallback { *; }
-keep class ir.brouzb.bzip.engine.ArchiveEntry { *; }

# Keep native JobService
-keep class ir.brouzb.bzip.cache.CacheCleanupJobService { *; }
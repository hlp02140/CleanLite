# Keep Shizuku UserService and AIDL interfaces intact under R8
-keep class com.cleanlite.app.shizuku.StorageUserService { *; }
-keep class com.cleanlite.app.shizuku.IStorageUserService** { *; }
-keep class rikka.shizuku.** { *; }

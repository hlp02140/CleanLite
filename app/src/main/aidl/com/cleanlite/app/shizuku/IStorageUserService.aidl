package com.cleanlite.app.shizuku;

import android.os.ParcelFileDescriptor;

interface IStorageUserService {
    void destroy() = 16777114;

    int scanDirectoriesToFd(in String[] rootPaths, in ParcelFileDescriptor outputFd, boolean includeHidden, String skipPackageName) = 1;

    String[] deletePaths(in String[] paths) = 2;

    ParcelFileDescriptor openFileReadOnly(String path) = 3;

    String[] computeHashes(in String[] paths, boolean fullHash) = 4;

    boolean deleteAppExternalDirs(String storageRoot, String packageName, boolean cacheOnly) = 5;

    int uninstallPackage(String packageName) = 6;

    String[] listSecondaryUsers() = 7;

    String[] listUserPackages(int userId) = 8;

    int uninstallPackageForUser(String packageName, int userId) = 9;

    String[] listPackagesForUser(int userId) = 10;

    String[] findMissingPaths(in String[] paths) = 11;
}

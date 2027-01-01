package com.local.filemanager.data;
import android.os.ParcelFileDescriptor;

interface IBrowser {
    void destroy() = 16777114;
    String children(String directory, int first) = 1;
    ParcelFileDescriptor read(String path, String identity) = 2;
    void change(String path, String identity, int owner, int group, int mode) = 3;
}

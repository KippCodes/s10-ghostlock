package com.beyond1q.s10root;

import android.os.ParcelFileDescriptor;
import com.beyond1q.s10root.IS10RootCallback;

interface IS10RootShell {
    void run(in ParcelFileDescriptor payload, IS10RootCallback callback) = 0;
    void verify(IS10RootCallback callback) = 1;
    void stop() = 2;
    oneway void destroy() = 16777114;
}

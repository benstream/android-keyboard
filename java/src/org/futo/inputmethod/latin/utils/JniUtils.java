/*
 * Copyright (C) 2012 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.futo.inputmethod.latin.utils;

import android.util.Log;

import org.futo.inputmethod.latin.define.JniLibName;

public final class JniUtils {
    private static final String TAG = JniUtils.class.getSimpleName();

    static {
        if (!FastInstructions.areSupported() || !load(JniLibName.FAST_JNI_LIB_NAME)) {
            load(JniLibName.JNI_LIB_NAME);
        }
    }

    private static boolean load(final String name) {
        try {
            System.loadLibrary(name);
            Log.i(TAG, "Loaded native library " + name);
            return true;
        } catch (UnsatisfiedLinkError ule) {
            Log.e(TAG, "Could not load native library " + name, ule);
            return false;
        }
    }

    private JniUtils() {
        // This utility class is not publicly instantiable.
    }

    public static void loadNativeLibrary() {
        // Ensures the static initializer is called
    }
}

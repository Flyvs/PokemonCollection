// Copyright (c) 2026 PaddlePaddle Authors. All Rights Reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.paddle.ocr.util

import android.util.Log
import org.opencv.android.OpenCVLoader

/** Initialisiert das native OpenCV-Paket aus der offiziellen Maven-Central-AAR. */
object OpenCVUtils {

    private const val TAG = "OpenCVUtils"

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(): Boolean {
        if (initialized) return true

        return try {
            initialized = OpenCVLoader.initLocal()
            if (!initialized) {
                Log.e(TAG, "OpenCVLoader.initLocal() hat false zurückgegeben.")
            }
            initialized
        } catch (error: UnsatisfiedLinkError) {
            Log.e(TAG, "Die native OpenCV-Bibliothek konnte nicht geladen werden.", error)
            false
        } catch (error: Exception) {
            Log.e(TAG, "OpenCV konnte nicht initialisiert werden.", error)
            false
        }
    }
}

package com.segmentify.segmentifyandroidsdk.utils

import android.util.Log

class SegmentifyLogger {
    companion object {
        // Every SDK log goes through LogSanitizer, so payload logs never print
        // credentials, tokens or full user/device identifiers.
        fun printErrorLog(message:String){
            Log.e(Constant.segmentfyErrorLog, LogSanitizer.sanitize(message))
        }

        fun printSuccessLog(message:String){
            Log.d(Constant.segmentfySuccessLog, LogSanitizer.sanitize(message))
        }
    }
}

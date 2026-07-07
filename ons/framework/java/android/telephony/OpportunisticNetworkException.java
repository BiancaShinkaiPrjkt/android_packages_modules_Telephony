/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.telephony;

import static com.android.telephony.flags.Flags.FLAG_ENABLE_ONS_MAINLINE_API;

import android.annotation.FlaggedApi;
import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.SystemApi;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Exception class for Opportunistic Network operations.
 */
@SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
@FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
public class OpportunisticNetworkException extends Exception {

    /**
     * ONS error code indicating an unknown or internal failure.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int OPPORTUNISTIC_NETWORK_ERROR_UNKNOWN = 0;

    /**
     * ONS error code indicating the remote service is not available.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int OPPORTUNISTIC_NETWORK_ERROR_SERVICE_NOT_AVAILABLE = 1;

    /**
     * ONS error code indicating the remote service encountered an IPC exception.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int OPPORTUNISTIC_NETWORK_ERROR_REMOTE_SERVICE_EXCEPTION = 2;

    @IntDef(prefix = {"OPPORTUNISTIC_NETWORK_ERROR_"}, value = {
            OPPORTUNISTIC_NETWORK_ERROR_UNKNOWN,
            OPPORTUNISTIC_NETWORK_ERROR_SERVICE_NOT_AVAILABLE,
            OPPORTUNISTIC_NETWORK_ERROR_REMOTE_SERVICE_EXCEPTION
    })
    @Retention(RetentionPolicy.SOURCE)
    @interface OnsError {}

    private final int mErrorCode;

    /**
     * Construct a new {@link OpportunisticNetworkException} with the specified detail message.
     *
     * @param message The detail message.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public OpportunisticNetworkException(@NonNull String message) {
        super(message);
        mErrorCode = OPPORTUNISTIC_NETWORK_ERROR_UNKNOWN;
    }

    /**
     * Construct a new {@link OpportunisticNetworkException} with the specified error code
     * and detail message.
     *
     * @param errorCode The error code.
     * @param message The detail message.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public OpportunisticNetworkException(@OnsError int errorCode, @NonNull String message) {
        super(message);
        mErrorCode = errorCode;
    }

    /**
     * Get the error code associated with this exception.
     *
     * @return The error code.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public int getErrorCode() {
        return mErrorCode;
    }
}

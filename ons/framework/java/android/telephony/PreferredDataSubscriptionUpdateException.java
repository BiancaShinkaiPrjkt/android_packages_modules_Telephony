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
 * Exception class for Preferred Data Subscription updates.
 */
@SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
@FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
public class PreferredDataSubscriptionUpdateException extends Exception {

    /**
     * Validation failed when trying to switch to preferred subscription.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int SET_OPPORTUNISTIC_SUB_VALIDATION_FAILED =
            TelephonyManager.SET_OPPORTUNISTIC_SUB_VALIDATION_FAILED;

    /**
     * The subscription is not valid. It must be an active opportunistic subscription.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION =
            TelephonyManager.SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION;

    /**
     * The subscription is not valid. It must be an opportunistic subscription.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE =
            TelephonyManager.SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE;

    /**
     * Subscription service encountered a remote exception.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int SET_OPPORTUNISTIC_SUB_REMOTE_SERVICE_EXCEPTION =
            TelephonyManager.SET_OPPORTUNISTIC_SUB_REMOTE_SERVICE_EXCEPTION;

    /**
     * OpportunisticNetworkService is not available.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int SET_OPPORTUNISTIC_SUB_SERVICE_NOT_AVAILABLE = 5;

    @IntDef(value = {
            SET_OPPORTUNISTIC_SUB_VALIDATION_FAILED,
            SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION,
            SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE,
            SET_OPPORTUNISTIC_SUB_REMOTE_SERVICE_EXCEPTION,
            SET_OPPORTUNISTIC_SUB_SERVICE_NOT_AVAILABLE
    })
    @Retention(RetentionPolicy.SOURCE)
    @interface PreferredDataSubscriptionUpdateError {}

    private final int mErrorCode;

    /**
     * Construct a new {@link PreferredDataSubscriptionUpdateException} with the specified error
     * code and detail message.
     *
     * @param errorCode The error code.
     * @param message The detail message.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public PreferredDataSubscriptionUpdateException(
            @PreferredDataSubscriptionUpdateError int errorCode, @NonNull String message) {
        super(message);
        mErrorCode = errorCode;
    }

    /**
     * Get the error code associated with this exception.
     *
     * @return The error code.
     */
    @PreferredDataSubscriptionUpdateError
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public int getErrorCode() {
        return mErrorCode;
    }
}

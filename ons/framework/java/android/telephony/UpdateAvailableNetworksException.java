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
 * Exception class for Update Available Networks failures.
 */
@SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
@FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
public class UpdateAvailableNetworksException extends Exception {

    /**
     * There is an unknown failure.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_UNKNOWN_FAILURE =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_UNKNOWN_FAILURE;

    /**
     * The request is aborted.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_ABORTED =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_ABORTED;

    /**
     * The parameter passed in is invalid.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_INVALID_ARGUMENTS =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_INVALID_ARGUMENTS;

    /**
     * No carrier privilege.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_NO_CARRIER_PRIVILEGE =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_CARRIER_PRIVILEGE;

    /**
     * The request to disable the modem stack failed. This is typically a transient failure
     * and the caller can retry the operation.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_DISABLE_MODEM_FAIL =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_DISABLE_MODEM_FAIL;

    /**
     * The request to enable the modem stack failed. This is typically a transient failure
     * and the caller can retry the operation.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_ENABLE_MODEM_FAIL =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_ENABLE_MODEM_FAIL;

    /**
     * Carrier app does not support multiple available networks.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_MULTIPLE_NETWORKS_NOT_SUPPORTED =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_MULTIPLE_NETWORKS_NOT_SUPPORTED;

    /**
     * The subscription is not valid. It must be an opportunistic subscription.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE;

    /**
     * There is no OpportunisticNetworkService.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_REMOTE_SERVICE_EXCEPTION =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_REMOTE_SERVICE_EXCEPTION;

    /**
     * OpportunisticNetworkService is disabled.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_SERVICE_IS_DISABLED =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SERVICE_IS_DISABLED;

    /**
     * SIM port is not available to switch to opportunistic subscription.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_SIM_PORT_NOT_AVAILABLE =
            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SIM_PORT_NOT_AVAILABLE;

    /**
     * OpportunisticNetworkService is not available.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final int UPDATE_AVAILABLE_NETWORKS_SERVICE_NOT_AVAILABLE = 12;

    @IntDef(value = {
            UPDATE_AVAILABLE_NETWORKS_UNKNOWN_FAILURE,
            UPDATE_AVAILABLE_NETWORKS_ABORTED,
            UPDATE_AVAILABLE_NETWORKS_INVALID_ARGUMENTS,
            UPDATE_AVAILABLE_NETWORKS_NO_CARRIER_PRIVILEGE,
            UPDATE_AVAILABLE_NETWORKS_DISABLE_MODEM_FAIL,
            UPDATE_AVAILABLE_NETWORKS_ENABLE_MODEM_FAIL,
            UPDATE_AVAILABLE_NETWORKS_MULTIPLE_NETWORKS_NOT_SUPPORTED,
            UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE,
            UPDATE_AVAILABLE_NETWORKS_REMOTE_SERVICE_EXCEPTION,
            UPDATE_AVAILABLE_NETWORKS_SERVICE_IS_DISABLED,
            UPDATE_AVAILABLE_NETWORKS_SIM_PORT_NOT_AVAILABLE,
            UPDATE_AVAILABLE_NETWORKS_SERVICE_NOT_AVAILABLE
    })
    @Retention(RetentionPolicy.SOURCE)
    @interface UpdateAvailableNetworksError {}

    private final int mErrorCode;

    /**
     * Construct a new {@link UpdateAvailableNetworksException} with the specified error
     * code and detail message.
     *
     * @param errorCode The error code.
     * @param message The detail message.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public UpdateAvailableNetworksException(
            @UpdateAvailableNetworksError int errorCode, @NonNull String message) {
        super(message);
        mErrorCode = errorCode;
    }

    /**
     * Get the error code associated with this exception.
     *
     * @return The error code.
     */
    @UpdateAvailableNetworksError
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public int getErrorCode() {
        return mErrorCode;
    }
}

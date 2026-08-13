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

package com.android.internal.telephony.ons;

import static com.android.internal.telephony.ons.OnsStatsLog.*;

/**
 * Helper class for logging ONS telemetry metrics using auto-generated OnsStatsLog.
 */
class OnsMetricsStats {
    private OnsMetricsStats() {}

    // Constants matching atoms.proto enums for OnsPreferredSubSwitch
    public static final int PREFER_SWITCH_UNKNOWN =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_UNKNOWN;
    public static final int PREFER_SWITCH_SUCCESS =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_SUCCESS;
    public static final int PREFER_SWITCH_VALIDATION_FAILED =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_VALIDATION_FAILED;
    public static final int PREFER_SWITCH_INACTIVE_SUB =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_INACTIVE_SUB;
    public static final int PREFER_SWITCH_PERMISSION_DENIED =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_PERMISSION_DENIED;
    public static final int PREFER_SWITCH_TIMEOUT =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_TIMEOUT;

    // Constants matching atoms.proto enums for CallerType
    public static final int CALLER_UNKNOWN =
            ONS_PREFERRED_SUB_SWITCH__CALLER_TYPE__CALLER_UNKNOWN;
    public static final int CALLER_CARRIER_APP =
            ONS_PREFERRED_SUB_SWITCH__CALLER_TYPE__CALLER_CARRIER_APP;
    public static final int CALLER_SYSTEM =
            ONS_PREFERRED_SUB_SWITCH__CALLER_TYPE__CALLER_SYSTEM;

    // Constants matching atoms.proto enums for SwitchDirection
    public static final int DIRECTION_UNKNOWN =
            ONS_PREFERRED_SUB_SWITCH__DIRECTION__DIRECTION_UNKNOWN;
    public static final int DIRECTION_SET_PREFERRED =
            ONS_PREFERRED_SUB_SWITCH__DIRECTION__DIRECTION_SET_PREFERRED;
    public static final int DIRECTION_CLEAR_PREFERRED =
            ONS_PREFERRED_SUB_SWITCH__DIRECTION__DIRECTION_CLEAR_PREFERRED;

    // Constants matching atoms.proto enums for OnsUpdateAvailableNetworksComplete
    public static final int UPDATE_NET_UNKNOWN =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_UNKNOWN;
    public static final int UPDATE_NET_SUCCESS =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_SUCCESS;
    public static final int UPDATE_NET_UNKNOWN_FAILURE =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_UNKNOWN_FAILURE;
    public static final int UPDATE_NET_INVALID_ARGUMENTS =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_INVALID_ARGUMENTS;
    public static final int UPDATE_NET_NO_OPPORTUNISTIC_SUB_AVAILABLE =
    ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_NO_OPPORTUNISTIC_SUB_AVAILABLE;
    public static final int UPDATE_NET_ENABLE_MODEM_FAIL =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_ENABLE_MODEM_FAIL;
    public static final int UPDATE_NET_DISABLE_MODEM_FAIL =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_DISABLE_MODEM_FAIL;
    public static final int UPDATE_NET_ABORTED =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_ABORTED;
    public static final int UPDATE_NET_NO_CARRIER_PRIVILEGE =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_NO_CARRIER_PRIVILEGE;
    public static final int UPDATE_NET_SERVICE_IS_DISABLED =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_SERVICE_IS_DISABLED;
    public static final int UPDATE_NET_MULTIPLE_NETWORKS_NOT_SUPPORTED =
    ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_MULTIPLE_NETWORKS_NOT_SUPPORTED;
    public static final int UPDATE_NET_SIM_PORT_NOT_AVAILABLE =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_SIM_PORT_NOT_AVAILABLE;
    public static final int UPDATE_NET_TIMEOUT =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__RESULT_CODE__UPDATE_NET_TIMEOUT;

    // Constants matching atoms.proto enums for BandScanned
    public static final int BAND_UNKNOWN =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__BAND_SCANNED__BAND_UNKNOWN;
    public static final int BAND_LTE_BAND48 =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__BAND_SCANNED__BAND_LTE_BAND48;
    public static final int BAND_NR_BAND71 =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__BAND_SCANNED__BAND_NR_BAND71;
    public static final int BAND_BOTH =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__BAND_SCANNED__BAND_BOTH;

    // Constants matching atoms.proto enums for LoggingSource
    public static final int LOGGING_SOURCE_UNKNOWN =
            ONS_PREFERRED_SUB_SWITCH__LOGGING_SOURCE__LOGGING_SOURCE_UNKNOWN;
    public static final int LOGGING_SOURCE_MAINLINE =
            ONS_PREFERRED_SUB_SWITCH__LOGGING_SOURCE__LOGGING_SOURCE_MAINLINE;
    public static final int LOGGING_SOURCE_PLATFORM =
            ONS_PREFERRED_SUB_SWITCH__LOGGING_SOURCE__LOGGING_SOURCE_PLATFORM;

    public static final int BAND_OTHER =
            ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE__BAND_SCANNED__BAND_OTHER;

    /**
     * Logs OnsPreferredSubSwitch atom.
     */
    public static void logPreferredSubSwitch(
            int resultCode,
            int callerType,
            int direction,
            boolean isValidationRequested,
            int carrierId,
            long latencyMillis,
            long validationLatencyMillis,
            int loggingSource) {
        write(
                ONS_PREFERRED_SUB_SWITCH,
                resultCode,
                callerType,
                direction,
                isValidationRequested,
                carrierId,
                latencyMillis,
                validationLatencyMillis,
                loggingSource);
    }

    /**
     * Logs OnsUpdateAvailableNetworksComplete atom.
     */
    public static void logUpdateAvailableNetworks(
            int resultCode,
            int callerType,
            long latencyMillis,
            int carrierId,
            boolean scanOccurred,
            long scanLatencyMillis,
            int bandScanned,
            int cellsScanned,
            int cellsMatched,
            long switchLatencyMillis,
            boolean switchOccurred,
            int loggingSource) {
        write(
                ONS_UPDATE_AVAILABLE_NETWORKS_COMPLETE,
                resultCode,
                callerType,
                latencyMillis,
                carrierId,
                scanOccurred,
                scanLatencyMillis,
                bandScanned,
                cellsScanned,
                cellsMatched,
                switchLatencyMillis,
                switchOccurred,
                loggingSource);
    }
}

/*
 * Copyright (C) 2018 The Android Open Source Project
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
 * limitations under the License
 */
package com.android.internal.telephony.ons;

import static android.telephony.AvailableNetworkInfo.PRIORITY_HIGH;
import static android.telephony.AvailableNetworkInfo.PRIORITY_MED;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.HandlerThread;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telephony.AvailableNetworkInfo;
import android.telephony.AccessNetworkConstants;
import android.telephony.CellInfo;
import android.telephony.CellInfoNr;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.UiccCardInfo;
import android.telephony.UiccPortInfo;
import android.telephony.euicc.EuiccManager;
import android.util.Log;

import androidx.test.runner.AndroidJUnit4;

import static com.android.internal.telephony.ons.ONSTestUtils.*;

import com.android.internal.telephony.flags.Flags;

import com.android.dx.mockito.inline.extended.ExtendedMockito;
import com.android.dx.mockito.inline.extended.StaticMockitoSession;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.stubbing.Answer;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@RunWith(AndroidJUnit4.class)
public class ONSProfileSelectorTest extends ONSBaseTest {

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private MyONSProfileSelector mONSProfileSelector;
    private int mResult;
    @Mock
    EuiccManager mMockEuiccManager;
    @Mock
    ONSNetworkScanCtlr mONSNetworkScanCtlr;
    @Mock
    TelephonyManager mSubscriptionBoundTelephonyManager;

    @Mock
    SubscriptionInfo mSubInfo;
    private static final String TAG = "ONSProfileSelectorTest";

    private final ONSProfileSelector.ONSProfileSelectionCallback mONSProfileSelectionCallback =
            new ONSProfileSelector.ONSProfileSelectionCallback() {
                public void onProfileSelectionDone() {
                    setReady(true);
                }
            };

    private final IUpdateAvailableNetworksCallback mUpdateAvailableNetworksCallback =
            new IUpdateAvailableNetworksCallback.Stub() {
                @Override
                public void onComplete(int result) {
                    Log.d(TAG, "mResult end:" + result);
                    mResult = result;
                    setReady(true);
                }
            };

    private final ISetOpportunisticDataCallback mSetOppDataCallback =
            new ISetOpportunisticDataCallback.Stub() {
                @Override
                public void onComplete(int result) {
                    Log.d(TAG, "mResult end:" + result);
                    mResult = result;
                    setReady(true);
                }
            };
    Answer<Void> mStartFastNetworkScanReceived = invocation -> {
        setReady(true);
        return null;
    };

    public class MyONSProfileSelector extends ONSProfileSelector {

        public SubscriptionManager.OnOpportunisticSubscriptionsChangedListener mProfileChngLstnrCpy;
        public BroadcastReceiver mProfileSelectorBroadcastReceiverCpy;
        public ONSNetworkScanCtlr.NetworkAvailableCallBack mNetworkAvailableCallBackCpy;

        public MyONSProfileSelector(Context c,
            MyONSProfileSelector.ONSProfileSelectionCallback aNSProfileSelectionCallback) {
            super(c, aNSProfileSelectionCallback);
        }

        public void triggerProfileUpdate() {
            mHandler.sendEmptyMessage(1);
        }

        public void updateOppSubs() {
            updateOpportunisticSubscriptions();
        }

        public int getCurrentPreferredData() {
            return mCurrentDataSubId;
        }

        public void setCurrentPreferredData(int subId) {
            mCurrentDataSubId = subId;
        }

        protected void init(Context c,
            MyONSProfileSelector.ONSProfileSelectionCallback aNSProfileSelectionCallback) {
            super.init(c, aNSProfileSelectionCallback);
            this.mSubscriptionManager = ONSProfileSelectorTest.this.mSubscriptionManager;
            this.mSubscriptionBoundTelephonyManager =
                ONSProfileSelectorTest.this.mSubscriptionBoundTelephonyManager;
            mProfileChngLstnrCpy = mProfileChangeListener;
            mProfileSelectorBroadcastReceiverCpy = null;
            mNetworkAvailableCallBackCpy = mNetworkAvailableCallBack;
            mNetworkScanCtlr = mONSNetworkScanCtlr;
        }
    }



    @Before
    public void setUp() throws Exception {
        super.setUp("ONSTest");
        MockitoAnnotations.initMocks(this);
    }

    @After
    public void tearDown() throws Exception {
    }

    private void initONSProfileSelector() {
        initONSProfileSelector(mContext);
    }

    private void initONSProfileSelector(Context context) {
        runUntilReady(
                () -> {
                    new HandlerThread("ONSProfileSelectorTest") {
                        @Override
                        protected void onLooperPrepared() {
                            mONSProfileSelector =
                                    new MyONSProfileSelector(
                                             context, mONSProfileSelectionCallback);
                            setReady(true);
                        }
                    }.start();
                });
    }

    private void runUntilReady(Runnable task) {
        mResult = -1;
        setReady(false);
        task.run();
        waitUntilReady();
        assertTrue(mReady);
    }

    private void verifySetPreferredDataSubIdWithResult(int subId, boolean validation, int result) {
        ArgumentCaptor<Consumer<Integer>> callbackCaptor = ArgumentCaptor.forClass(Consumer.class);
        verify(mSubscriptionManager)
                .setPreferredDataSubscriptionId(
                        eq(subId), eq(validation), any(), callbackCaptor.capture());
        Consumer<Integer> callback = callbackCaptor.getAllValues().get(0);
        assertNotNull(callback);
        callback.accept(result);
    }

    @Test
    public void testStartProfileSelectionWithNoOpportunisticSub() {
        List<String> mccMncs = List.of("310210");
        ArrayList<AvailableNetworkInfo> availableNetworkInfos =
                new ArrayList<>(
                        List.of(
                                new AvailableNetworkInfo(
                                        1, PRIORITY_HIGH, mccMncs, new ArrayList<Integer>())));
        addUiccCardInfo(List.of(createMockPortInfo("", 1, 1, false)));
        addOppSubscriptions(List.of());
        doReturn(true).when(mONSNetworkScanCtlr).startFastNetworkScan(any());
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.mTelephonyManager = mMockTelephonyManager;
                    mONSProfileSelector.mEuiccManager = mMockEuiccManager;
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });

        assertEquals(
                TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE, mResult);
    }

    @Test
    public void testStartProfileSelectionSuccess() {
        int subId = 5;
        SubscriptionInfo subscriptionInfo1 =
                createMockSubInfo(subId, 1, "310", "210", true, true, 1, 1);
        SubscriptionInfo subscriptionInfo2 =
                createMockSubInfo(6, 1, "310", "211", true, false, 1, 0);
        addActiveSubscriptions(List.of(subscriptionInfo1, subscriptionInfo2));
        addOppSubscriptions(List.of(subscriptionInfo1));
        ArrayList<CellInfo> results = new ArrayList<>(List.of(createCellInfoLte(310, 210)));
        List<String> mccMncs = List.of("310210");
        ArrayList<AvailableNetworkInfo> availableNetworkInfos =
                new ArrayList<>(
                        List.of(
                                new AvailableNetworkInfo(
                                        subId, PRIORITY_HIGH, mccMncs, List.of())));
        doAnswer(mStartFastNetworkScanReceived)
                .when(mONSNetworkScanCtlr)
                .startFastNetworkScan(eq(availableNetworkInfos));
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });
        runUntilReady(
                () -> {
                    mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(results);
                });

        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS, mResult);
    }

    private CellInfo createCellInfoLte(int mcc, int mnc) {
        return createMockCellInfoLte(String.valueOf(mcc), String.valueOf(mnc), 1, 1, 1);
    }

    private void addActiveSubscriptions(List<SubscriptionInfo> subInfos) {
        doReturn(subInfos).when(mSubscriptionManager).getActiveSubscriptionInfoList();
        doReturn(subInfos).when(mSubscriptionManager).getCompleteActiveSubscriptionInfoList();
        subInfos.forEach(
                subInfo -> {
                    int subId = subInfo.getSubscriptionId();
                    int slotIndex = subInfo.getSimSlotIndex();
                    doReturn(true).when(mSubscriptionManager).isActiveSubscriptionId(subId);
                    doReturn(true).when(mSubscriptionManager).isActiveSubscriptionId(subId);
                    doReturn(subInfo).when(mSubscriptionManager).getActiveSubscriptionInfo(subId);
                    doReturn(true)
                            .when(mSubscriptionBoundTelephonyManager)
                            .enableModemForSlot(eq(slotIndex), anyBoolean());
                });
    }

    private void addOppSubscriptions(List<SubscriptionInfo> oppSubList) {
        doReturn(oppSubList).when(mSubscriptionManager).getOpportunisticSubscriptions();
    }

    private void addUiccCardInfo(List<UiccPortInfo> portInfoList) {
        UiccCardInfo cardInfo = createMockCardInfo(true, 1, "", 0, false, true, portInfoList);
        doReturn(List.of(cardInfo)).when(mMockTelephonyManager).getUiccCardsInfo();
        doReturn(mMockEuiccManager).when(mMockEuiccManager).createForCardId(1);

        portInfoList.forEach(
                portInfo -> {
                        int portIndex = portInfo.getPortIndex();
                        doReturn(true)
                                .when(mMockEuiccManager)
                                .isSimPortAvailable(portIndex);
                });
    }

    @Test
    public void testStartProfileSelectionWithDifferentPrioritySubInfo() {
        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", true, true, 1, 0);
        SubscriptionInfo subscriptionInfo_2 =
                createMockSubInfo(8, 1, "311", "480", true, true, 1, 1);
        ArrayList<CellInfo> results =
                new ArrayList<>(List.of(createCellInfoLte(310, 210), createCellInfoLte(311, 480)));
        ArrayList<AvailableNetworkInfo> availableNetworkInfos =
                new ArrayList<>(
                        List.of(
                                new AvailableNetworkInfo(
                                        5, PRIORITY_MED, List.of("310210"), List.of()),
                                new AvailableNetworkInfo(
                                        8, PRIORITY_HIGH, List.of("311480"), List.of())));
        addActiveSubscriptions(List.of(subscriptionInfo, subscriptionInfo_2));
        addOppSubscriptions(List.of(subscriptionInfo, subscriptionInfo_2));
        doAnswer(mStartFastNetworkScanReceived)
                .when(mONSNetworkScanCtlr)
                .startFastNetworkScan(eq(availableNetworkInfos));
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });
        int bestSubId = mONSProfileSelector.retrieveBestSubscription(results);
        assertEquals(8, bestSubId);
        runUntilReady(
                () -> {
                    mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(results);
                });

        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS, mResult);
    }

    @Test
    public void testStartProfileSelectionWithActivePrimarySimOnESim() {
        ArrayList<AvailableNetworkInfo> availableNetworkInfos =
                new ArrayList<>(
                        List.of(
                                new AvailableNetworkInfo(
                                        5,
                                        PRIORITY_MED,
                                        List.of("310210"),
                                        new ArrayList<Integer>())));
        addActiveSubscriptions(
                List.of(
                        createMockSubInfo(5, 1, "310", "210", true, false, 1839, 1),
                        createMockSubInfo(6, 1, "310", "211", true, true, 1839, 2)));
        addOppSubscriptions(List.of());
        addUiccCardInfo(
                List.of(createMockPortInfo("1", 0, 0, false), createMockPortInfo("2", 1, 1, true)));
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.mTelephonyManager = mMockTelephonyManager;
                    mONSProfileSelector.mEuiccManager = mMockEuiccManager;
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });

        assertEquals(
                TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE, mResult);
    }

    @Test
    public void testSelectProfileForDataWithNoOpportunisticSub() {
        addOppSubscriptions(List.of());
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.selectProfileForData(1, false, mSetOppDataCallback);
                });

        assertEquals(
                TelephonyManager.SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE, mResult);
    }

    @Test
    public void testSelectProfileForDataWithInActiveSub() {
        addActiveSubscriptions(
                List.of(
                        createMockSubInfo(5, 1, "310", "210", false, false, 0, 0)));
        addOppSubscriptions(List.of());
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.selectProfileForData(5, false, mSetOppDataCallback);
                });

        assertEquals(
                TelephonyManager.SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE, mResult);
    }

    @Test
    public void testselectProfileForDataWithInvalidSubId() {
        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", false, false, 0, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.selectProfileForData(
                            SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                            false,
                            mSetOppDataCallback);
                });

        assertEquals(
                TelephonyManager.SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE, mResult);
    }

    @Test
    public void testselectProfileForDataWithValidSub() {
        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", false, false, 0, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        initONSProfileSelector();
        int resultFromSubMan = 42;

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.selectProfileForData(5, false, mSetOppDataCallback);
                    verifySetPreferredDataSubIdWithResult(5, false, resultFromSubMan);
                });

        assertEquals(resultFromSubMan, mResult);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testSelectProfileForDataWithValidSub_telemetryEnabled_systemCaller() {
        Context mockContext = org.mockito.Mockito.mock(Context.class);
        doReturn(Context.TELEPHONY_SUBSCRIPTION_SERVICE).when(mockContext)
                .getSystemServiceName(SubscriptionManager.class);
        doReturn(Context.TELEPHONY_SERVICE).when(mockContext)
                .getSystemServiceName(TelephonyManager.class);
        doReturn(Context.EUICC_SERVICE).when(mockContext)
                .getSystemServiceName(EuiccManager.class);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SERVICE);
        doReturn(mMockEuiccManager).when(mockContext)
                .getSystemService(Context.EUICC_SERVICE);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(SubscriptionManager.class);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(TelephonyManager.class);
        doReturn(mMockEuiccManager).when(mockContext)
                .getSystemService(EuiccManager.class);
        doReturn(mSubscriptionBoundTelephonyManager).when(mMockTelephonyManager)
                .createForSubscriptionId(anyInt());
        doReturn(PackageManager.PERMISSION_GRANTED)
                .when(mockContext).checkCallingOrSelfPermission(
                        android.Manifest.permission.MODIFY_PHONE_STATE);

        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", false, true, 0, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        initONSProfileSelector(mockContext);
        int resultFromSubMan = 42;

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.selectProfileForData(5, false, mSetOppDataCallback);
                    verifySetPreferredDataSubIdWithResult(5, false, resultFromSubMan);
                });

        assertEquals(resultFromSubMan, mResult);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testSelectProfileForDataWithValidSub_telemetryEnabled_carrierCaller() {
        Context mockContext = org.mockito.Mockito.mock(Context.class);
        doReturn(Context.TELEPHONY_SUBSCRIPTION_SERVICE).when(mockContext)
                .getSystemServiceName(SubscriptionManager.class);
        doReturn(Context.TELEPHONY_SERVICE).when(mockContext)
                .getSystemServiceName(TelephonyManager.class);
        doReturn(Context.EUICC_SERVICE).when(mockContext)
                .getSystemServiceName(EuiccManager.class);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SERVICE);
        doReturn(mMockEuiccManager).when(mockContext)
                .getSystemService(Context.EUICC_SERVICE);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(SubscriptionManager.class);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(TelephonyManager.class);
        doReturn(mMockEuiccManager).when(mockContext).getSystemService(EuiccManager.class);
        doReturn(mSubscriptionBoundTelephonyManager).when(mMockTelephonyManager)
                .createForSubscriptionId(anyInt());
        doReturn(PackageManager.PERMISSION_DENIED)
                .when(mockContext).checkCallingOrSelfPermission(
                        android.Manifest.permission.MODIFY_PHONE_STATE);

        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", false, true, 0, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        initONSProfileSelector(mockContext);
        int resultFromSubMan = 42;

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.selectProfileForData(5, false, mSetOppDataCallback);
                    verifySetPreferredDataSubIdWithResult(5, false, resultFromSubMan);
                });

        assertEquals(resultFromSubMan, mResult);
    }

    @Test
    public void testStartProfileSelectionSuccessWithSameArgumentsAgain() {
        SubscriptionInfo subscriptionInfo1 =
                createMockSubInfo(5, 1, "310", "210", true, true, 1, 0);
        SubscriptionInfo subscriptionInfo2 =
                createMockSubInfo(6, 1, "310", "210", true, false, 1, 0);
        addActiveSubscriptions(List.of(subscriptionInfo1, subscriptionInfo2));
        addOppSubscriptions(List.of(subscriptionInfo1));
        ArrayList<CellInfo> results = new ArrayList<>(List.of(createCellInfoLte(310, 210)));
        ArrayList<AvailableNetworkInfo> availableNetworkInfos =
                new ArrayList<>(
                        List.of(
                                new AvailableNetworkInfo(
                                        5, PRIORITY_HIGH, List.of("310210"), List.of())));
        doAnswer(mStartFastNetworkScanReceived)
                .when(mONSNetworkScanCtlr)
                .startFastNetworkScan(eq(availableNetworkInfos));
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });
        runUntilReady(
                () -> {
                    mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(results);
                });

        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS, mResult);

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });
        runUntilReady(
                () -> {
                    mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(results);
                });

        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS, mResult);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testMapPreferredSwitchResult() {
        assertEquals(OnsMetricsStats.PREFER_SWITCH_SUCCESS,
                ONSProfileSelector.mapPreferredSwitchResult(
                        TelephonyManager.SET_OPPORTUNISTIC_SUB_SUCCESS));

        assertEquals(OnsMetricsStats.PREFER_SWITCH_VALIDATION_FAILED,
                ONSProfileSelector.mapPreferredSwitchResult(
                        TelephonyManager.SET_OPPORTUNISTIC_SUB_VALIDATION_FAILED));

        assertEquals(OnsMetricsStats.PREFER_SWITCH_INACTIVE_SUB,
                ONSProfileSelector.mapPreferredSwitchResult(
                        TelephonyManager.SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION));

        assertEquals(OnsMetricsStats.PREFER_SWITCH_INACTIVE_SUB,
                ONSProfileSelector.mapPreferredSwitchResult(
                        TelephonyManager.SET_OPPORTUNISTIC_SUB_NO_OPPORTUNISTIC_SUB_AVAILABLE));

        assertEquals(OnsMetricsStats.PREFER_SWITCH_PERMISSION_DENIED,
                ONSProfileSelector.mapPreferredSwitchResult(
                        TelephonyManager.SET_OPPORTUNISTIC_SUB_REMOTE_SERVICE_EXCEPTION));

        assertEquals(OnsMetricsStats.PREFER_SWITCH_UNKNOWN,
                ONSProfileSelector.mapPreferredSwitchResult(-1));
        assertEquals(OnsMetricsStats.PREFER_SWITCH_UNKNOWN,
                ONSProfileSelector.mapPreferredSwitchResult(999));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testMapUpdateNetworksResult() {
        assertEquals(OnsMetricsStats.UPDATE_NET_SUCCESS,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS));

        assertEquals(OnsMetricsStats.UPDATE_NET_UNKNOWN_FAILURE,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_UNKNOWN_FAILURE));

        assertEquals(OnsMetricsStats.UPDATE_NET_INVALID_ARGUMENTS,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_INVALID_ARGUMENTS));

        assertEquals(OnsMetricsStats.UPDATE_NET_NO_OPPORTUNISTIC_SUB_AVAILABLE,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE));

        assertEquals(OnsMetricsStats.UPDATE_NET_DISABLE_MODEM_FAIL,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_DISABLE_MODEM_FAIL));

        assertEquals(OnsMetricsStats.UPDATE_NET_ENABLE_MODEM_FAIL,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_ENABLE_MODEM_FAIL));

        assertEquals(OnsMetricsStats.UPDATE_NET_MULTIPLE_NETWORKS_NOT_SUPPORTED,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager
                                .UPDATE_AVAILABLE_NETWORKS_MULTIPLE_NETWORKS_NOT_SUPPORTED));

        assertEquals(OnsMetricsStats.UPDATE_NET_NO_CARRIER_PRIVILEGE,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_CARRIER_PRIVILEGE));

        assertEquals(OnsMetricsStats.UPDATE_NET_ABORTED,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_ABORTED));

        assertEquals(OnsMetricsStats.UPDATE_NET_SIM_PORT_NOT_AVAILABLE,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SIM_PORT_NOT_AVAILABLE));

        assertEquals(OnsMetricsStats.UPDATE_NET_SERVICE_IS_DISABLED,
                ONSProfileSelector.mapUpdateNetworksResult(
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SERVICE_IS_DISABLED));

        assertEquals(OnsMetricsStats.UPDATE_NET_UNKNOWN,
                ONSProfileSelector.mapUpdateNetworksResult(-1));
        assertEquals(OnsMetricsStats.UPDATE_NET_UNKNOWN,
                ONSProfileSelector.mapUpdateNetworksResult(999));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testLoggingUpdateNetworksCallback() throws Exception {
        initONSProfileSelector();
        ONSProfileSelector.LoggingUpdateNetworksCallback cb =
                mONSProfileSelector.new LoggingUpdateNetworksCallback(
                        mUpdateAvailableNetworksCallback, OnsMetricsStats.CALLER_SYSTEM, 1, 0);
        assertEquals(mUpdateAvailableNetworksCallback.asBinder(), cb.asBinder());
        cb.onComplete(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS);
        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS, mResult);
    }

    @Test
    public void testLoggingUpdateNetworksCallback_telemetryStateUpdates() throws Exception {
        initONSProfileSelector();
        ONSProfileSelector.LoggingUpdateNetworksCallback cb =
                mONSProfileSelector.new LoggingUpdateNetworksCallback(
                        mUpdateAvailableNetworksCallback, OnsMetricsStats.CALLER_SYSTEM, 1, 0);
        Field field = ONSProfileSelector.class.getDeclaredField("mNetworkScanCallback");
        field.setAccessible(true);
        field.set(mONSProfileSelector, cb);

        // Simulate scan start
        cb.mTelemetryScanStartTime = android.os.SystemClock.elapsedRealtime() - 100;

        // Simulate network availability with NO match
        mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(
                new ArrayList<>(List.of(createCellInfoLte(310, 210))));

        assertTrue(cb.mTelemetryScanLatency > 0);
        assertEquals(1, cb.mTelemetryCellsScanned);
        assertEquals(0, cb.mTelemetryCellsMatched);

        // Simulate network availability with match
        Field availableNetworksField = ONSProfileSelector.class
                .getDeclaredField("mAvailableNetworkInfos");
        availableNetworksField.setAccessible(true);
        ArrayList<AvailableNetworkInfo> availableNetworkInfos =
                new ArrayList<>(List.of(
                        new AvailableNetworkInfo(5, PRIORITY_HIGH, List.of("310210"), List.of())));
        availableNetworksField.set(mONSProfileSelector, availableNetworkInfos);

        doReturn(true).when(mSubscriptionManager).isActiveSubscriptionId(5);
        doReturn(true).when(mSubscriptionManager).isActiveSubscriptionId(5);
        doReturn(createMockSubInfo(5, 1, null, null, false, false, 0, 0))
                .when(mSubscriptionManager).getActiveSubscriptionInfo(5);
        doReturn(true).when(mSubscriptionBoundTelephonyManager)
                .enableModemForSlot(anyInt(), anyBoolean());

        cb.mTelemetryScanLatency = 0; // reset
        cb.mTelemetryScanStartTime = android.os.SystemClock.elapsedRealtime() - 100;
        field.set(mONSProfileSelector, cb);
        mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(
                new ArrayList<>(List.of(createCellInfoLte(310, 210))));

        assertTrue(cb.mTelemetryScanLatency > 0);
        assertEquals(1, cb.mTelemetryCellsScanned);
        assertEquals(1, cb.mTelemetryCellsMatched);

        // Simulate error
        cb.mTelemetryScanLatency = 0; // reset
        cb.mTelemetryScanStartTime = android.os.SystemClock.elapsedRealtime() - 100;
        field.set(mONSProfileSelector, cb);
        mONSProfileSelector.mNetworkAvailableCallBackCpy.onError(
                TelephonyManager.UPDATE_AVAILABLE_NETWORKS_UNKNOWN_FAILURE);

        assertTrue(cb.mTelemetryScanLatency > 0);
    }

    @Test
    public void testStopProfileSelectionWithPreferredDataOnSame() {
        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", true, true, 0, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        doReturn(5).when(mSubscriptionManager).getPreferredDataSubscriptionId();
        doReturn(true)
                .when(mSubscriptionBoundTelephonyManager)
                .enableModemForSlot(anyInt(), anyBoolean());
        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.setCurrentPreferredData(5);
                    mONSProfileSelector.stopProfileSelection(mUpdateAvailableNetworksCallback);
                });

        assertEquals(
                SubscriptionManager.DEFAULT_SUBSCRIPTION_ID,
                mONSProfileSelector.getCurrentPreferredData());
    }

    @Test
    public void testStopProfileSelectionWithPreferredDataOnDifferent() {
        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", true, true, 0, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        doReturn(4).when(mSubscriptionManager).getPreferredDataSubscriptionId();
        initONSProfileSelector();

        mONSProfileSelector.updateOppSubs();
        mONSProfileSelector.setCurrentPreferredData(5);
        mONSProfileSelector.stopProfileSelection(null);

        assertEquals(5, mONSProfileSelector.getCurrentPreferredData());
    }

    /**
     * 2 - Primary active subscriptions and
     * 1 - Inactive opportunistic subscription
     */
    @Test
    public void testAvailablePortWhenTwoPrimarySIMsAreActive() {
        SubscriptionInfo oppSubInfo =
                createMockSubInfo(4, -1, "110", "210", true, true, 2839, INVALID_PORT_INDEX);
        SubscriptionInfo primarySubInfo1 =
                createMockSubInfo(5, 0, "310", "210", true, false, 1839, 0);
        SubscriptionInfo primarySubInfo2 =
                createMockSubInfo(6, 0, "310", "211", true, false, 1839, 1);
        addActiveSubscriptions(List.of(primarySubInfo1, primarySubInfo2));
        addOppSubscriptions(List.of(oppSubInfo));
        addUiccCardInfo(
                List.of(createMockPortInfo("", 0, 0, true), createMockPortInfo("", 1, 0, true)));
        // Explicitly override the sim ports to be unavailable.
        doReturn(false).when(mMockEuiccManager).isSimPortAvailable(0);
        doReturn(false).when(mMockEuiccManager).isSimPortAvailable(1);
        initONSProfileSelector();

        mONSProfileSelector.mTelephonyManager = mMockTelephonyManager;
        mONSProfileSelector.mEuiccManager = mMockEuiccManager;
        int portIdx = mONSProfileSelector.getAvailableESIMPortIndex();

        assertEquals(INVALID_PORT_INDEX, portIdx);
    }

    /**
     * 1 - Primary active subscription and
     * 1 - Active opportunistic subscription
     */
    @Test
    public void testAvailablePortWhenOpportunisticEsimIsActive() {
        SubscriptionInfo oppSubInfo =
                createMockSubInfo(5, 1, "310", "210", true, true, 1839, 0);
        SubscriptionInfo primarySubInfo =
                createMockSubInfo(6, 1, "310", "211", true, false, 1839, 1);
        addActiveSubscriptions(List.of(oppSubInfo, primarySubInfo));
        addOppSubscriptions(List.of(oppSubInfo));
        initONSProfileSelector();

        int portIdx = mONSProfileSelector.getAvailableESIMPortIndex();

        assertEquals(0, portIdx);
    }

    /** 2 - Active opportunistic subscriptions. */
    @Test
    public void testAvailablePortWhenTwoOpportunisticEsimsAreActive() {
        SubscriptionInfo oppSubInfo1 =
                createMockSubInfo(5, 1, "310", "210", true, true, 1839, 0);
        SubscriptionInfo oppSubInfo2 =
                createMockSubInfo(6, 1, "310", "211", true, true, 1839, 1);
        addActiveSubscriptions(List.of(oppSubInfo1, oppSubInfo2));
        addOppSubscriptions(List.of(oppSubInfo1, oppSubInfo2));
        initONSProfileSelector();

        int portIdx = mONSProfileSelector.getAvailableESIMPortIndex();
        assertTrue(portIdx == 0 || portIdx == 1);
    }

    /**
     * 1 - Primary active subscription and
     * 1 - Active opportunistic subscription
     * 2 - Inactive opportunistic subscriptions
     */
    @Test
    public void testAvailablePortWhenOpportunisticEsimIsActiveAndInactiveSubscriptions() {
        SubscriptionInfo oppSubInfo1 =
                createMockSubInfo(5, 1, "310", "210", true, true, 1839, 1);
        SubscriptionInfo oppSubInfo2 =
                createMockSubInfo(7, 1, "310", "210", true, true, 1839, INVALID_PORT_INDEX);
        SubscriptionInfo oppSubInfo3 =
                createMockSubInfo(8, 1, "310", "210", true, true, 1839, INVALID_PORT_INDEX);
        SubscriptionInfo primarySubInfo =
                createMockSubInfo(6, 1, "310", "211", true, false, 1839, 0);
        addActiveSubscriptions(List.of(oppSubInfo1, primarySubInfo));
        addOppSubscriptions(List.of(oppSubInfo1, oppSubInfo2, oppSubInfo3));
        initONSProfileSelector();

        int portIdx = mONSProfileSelector.getAvailableESIMPortIndex();

        assertEquals(1, portIdx);
    }

    @Test
    public void testAvailablePortWhenOnlyInactiveSubscriptions() {
        SubscriptionInfo oppSubInfo1 =
                createMockSubInfo(5, 1, "310", "210", true, true, 1839, INVALID_PORT_INDEX);
        SubscriptionInfo oppSubInfo2 =
                createMockSubInfo(7, 1, "310", "210", true, true, 1839, INVALID_PORT_INDEX);
        addActiveSubscriptions(List.of());
        addOppSubscriptions(List.of(oppSubInfo1, oppSubInfo2));
        addUiccCardInfo(
                List.of(createMockPortInfo("", 0, 0, false), createMockPortInfo("", 1, 0, false)));
        initONSProfileSelector();
        mONSProfileSelector.mTelephonyManager = mMockTelephonyManager;
        mONSProfileSelector.mEuiccManager = mMockEuiccManager;

        int portIdx = mONSProfileSelector.getAvailableESIMPortIndex();

        assertTrue(portIdx == 0 || portIdx == 1);
    }

    @Test
    public void testGetMncMccFromCellInfoNr() {
        initONSProfileSelector();

        CellInfoNr cellinfoNr = createMockCellInfoNr("111", "222", 0, 0, 0);

        assertEquals(mONSProfileSelector.getMcc(cellinfoNr), "111");
        assertEquals(mONSProfileSelector.getMnc(cellinfoNr), "222");
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_IS_PRIVATE_NETWORK_API)
    public void testStartProfileSelectionWithActiveOpportunisticNonEmbeddedSub() {
        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", false, true, 1, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        addUiccCardInfo(List.of(createMockPortInfo("1", 0, 0, false)));
        doReturn(false).when(mMockEuiccManager).isSimPortAvailable(0);

        List<String> mccMncs = List.of("310210");
        ArrayList<AvailableNetworkInfo> availableNetworkInfos =
                new ArrayList<>(
                        List.of(
                                new AvailableNetworkInfo(
                                        5, PRIORITY_HIGH, mccMncs, new ArrayList<Integer>())));

        doAnswer(mStartFastNetworkScanReceived)
                .when(mONSNetworkScanCtlr)
                .startFastNetworkScan(eq(availableNetworkInfos));

        initONSProfileSelector();

        runUntilReady(
                () -> {
                    mONSProfileSelector.mTelephonyManager = mMockTelephonyManager;
                    mONSProfileSelector.mEuiccManager = mMockEuiccManager;
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });

        runUntilReady(
                () -> {
                    mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(
                            new ArrayList<>(List.of(createCellInfoLte(310, 210))));
                });

        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS, mResult);
        verify(mONSNetworkScanCtlr).startFastNetworkScan(eq(availableNetworkInfos));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testStartProfileSelection_telemetryBands() throws Exception {
        runTelemetryBandTest(
                List.of(AccessNetworkConstants.EutranBand.BAND_48,
                        AccessNetworkConstants.NgranBands.BAND_71),
                OnsMetricsStats.BAND_BOTH);

        runTelemetryBandTest(
                List.of(AccessNetworkConstants.EutranBand.BAND_48),
                OnsMetricsStats.BAND_LTE_BAND48);

        runTelemetryBandTest(
                List.of(AccessNetworkConstants.NgranBands.BAND_71),
                OnsMetricsStats.BAND_NR_BAND71);

        runTelemetryBandTest(
                List.of(AccessNetworkConstants.EutranBand.BAND_41),
                OnsMetricsStats.BAND_OTHER);

        runTelemetryBandTest(
                List.of(),
                OnsMetricsStats.BAND_UNKNOWN);
    }

    private void runTelemetryBandTest(List<Integer> bands, int expectedTelemetryBand)
            throws Exception {
        this.tearDown();
        this.setUp();

        int subId = 5;

        Context mockContext = org.mockito.Mockito.mock(Context.class);
        doReturn(Context.TELEPHONY_SUBSCRIPTION_SERVICE).when(mockContext)
                .getSystemServiceName(SubscriptionManager.class);
        doReturn(Context.TELEPHONY_SERVICE).when(mockContext)
                .getSystemServiceName(TelephonyManager.class);
        doReturn(Context.EUICC_SERVICE).when(mockContext)
                .getSystemServiceName(EuiccManager.class);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SERVICE);
        doReturn(mMockEuiccManager).when(mockContext)
                .getSystemService(Context.EUICC_SERVICE);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(SubscriptionManager.class);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(TelephonyManager.class);
        doReturn(mMockEuiccManager).when(mockContext).getSystemService(EuiccManager.class);
        doReturn(mSubscriptionBoundTelephonyManager).when(mMockTelephonyManager)
                .createForSubscriptionId(anyInt());

        initONSProfileSelector(mockContext);

        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(subId, 1, "310", "210", true, true, 1, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        addUiccCardInfo(List.of(createMockPortInfo("1", 0, 0, false)));
        doReturn(false).when(mMockEuiccManager).isSimPortAvailable(0);

        doReturn(false).when(mSubscriptionManager).isActiveSubscriptionId(subId);
        doReturn(List.of(subscriptionInfo)).when(mSubscriptionManager)
                .getAvailableSubscriptionInfoList();

        ArrayList<AvailableNetworkInfo> availableNetworks = new ArrayList<>();
        ArrayList<Integer> bandsList = new ArrayList<>(bands);
        availableNetworks.add(new AvailableNetworkInfo(subId, 1,
                new ArrayList<>(List.of("310210")), bandsList));

        doAnswer(mStartFastNetworkScanReceived)
                .when(mONSNetworkScanCtlr)
                .startFastNetworkScan(any());

        runUntilReady(
                () -> {
                    mONSProfileSelector.mEuiccManager = mMockEuiccManager;
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(availableNetworks,
                            new IUpdateAvailableNetworksCallback.Stub() {
                                @Override public void onComplete(int result) {}
                            });
                });

        Field callbackField = ONSProfileSelector.class
                .getDeclaredField("mNetworkScanCallback");
        callbackField.setAccessible(true);
        ONSProfileSelector.LoggingUpdateNetworksCallback cbSystem =
                (ONSProfileSelector.LoggingUpdateNetworksCallback) callbackField
                        .get(mONSProfileSelector);

        Field bandScannedField = ONSProfileSelector
                .LoggingUpdateNetworksCallback.class
                .getDeclaredField("mTelemetryBandScanned");
        bandScannedField.setAccessible(true);
        assertEquals(expectedTelemetryBand, bandScannedField.get(cbSystem));

        Field carrierIdField = ONSProfileSelector
                .LoggingUpdateNetworksCallback.class
                .getDeclaredField("mCarrierId");
        carrierIdField.setAccessible(true);
        assertEquals(1, carrierIdField.get(cbSystem));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testStartProfileSelection_telemetryWrapperSetup() throws Exception {
        int subId = 5;

        Context mockContext = org.mockito.Mockito.mock(Context.class);
        doReturn(Context.TELEPHONY_SUBSCRIPTION_SERVICE).when(mockContext)
                .getSystemServiceName(SubscriptionManager.class);
        doReturn(Context.TELEPHONY_SERVICE).when(mockContext)
                .getSystemServiceName(TelephonyManager.class);
        doReturn(Context.EUICC_SERVICE).when(mockContext)
                .getSystemServiceName(EuiccManager.class);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(Context.TELEPHONY_SERVICE);
        doReturn(mMockEuiccManager).when(mockContext).getSystemService(Context.EUICC_SERVICE);
        doReturn(mSubscriptionManager).when(mockContext)
                .getSystemService(SubscriptionManager.class);
        doReturn(mMockTelephonyManager).when(mockContext)
                .getSystemService(TelephonyManager.class);
        doReturn(mMockEuiccManager).when(mockContext).getSystemService(EuiccManager.class);
        doReturn(mSubscriptionBoundTelephonyManager).when(mMockTelephonyManager)
                .createForSubscriptionId(anyInt());

        initONSProfileSelector(mockContext);

        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(subId, 1, "310", "210", true, true, 1, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        addUiccCardInfo(List.of(createMockPortInfo("1", 0, 0, false)));
        doReturn(false).when(mMockEuiccManager).isSimPortAvailable(0);
        doReturn(false).when(mSubscriptionManager).isActiveSubscriptionId(subId);

        ArrayList<AvailableNetworkInfo> availableNetworks = new ArrayList<>();
        availableNetworks.add(new AvailableNetworkInfo(subId, 1,
                new ArrayList<>(List.of("310210")), new ArrayList<>()));

        doAnswer(mStartFastNetworkScanReceived)
                .when(mONSNetworkScanCtlr)
                .startFastNetworkScan(any());

        doReturn(android.content.pm.PackageManager.PERMISSION_GRANTED).when(mockContext)
                .checkCallingOrSelfPermission(android.Manifest.permission.MODIFY_PHONE_STATE);

        runUntilReady(
                () -> {
                    mONSProfileSelector.mEuiccManager = mMockEuiccManager;
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(availableNetworks,
                            new IUpdateAvailableNetworksCallback.Stub() {
                                @Override public void onComplete(int result) {}
                            });
                });

        Field callbackField = ONSProfileSelector.class
                .getDeclaredField("mNetworkScanCallback");
        callbackField.setAccessible(true);
        ONSProfileSelector.LoggingUpdateNetworksCallback cbSystem =
                (ONSProfileSelector.LoggingUpdateNetworksCallback) callbackField
                        .get(mONSProfileSelector);
        Field callerTypeField = ONSProfileSelector
                .LoggingUpdateNetworksCallback.class
                .getDeclaredField("mCallerType");
        callerTypeField.setAccessible(true);
        assertEquals(OnsMetricsStats.CALLER_SYSTEM, callerTypeField.get(cbSystem));
        Field carrierIdField = ONSProfileSelector
                .LoggingUpdateNetworksCallback.class
                .getDeclaredField("mCarrierId");
        carrierIdField.setAccessible(true);
        assertEquals(1, carrierIdField.get(cbSystem));

        doReturn(android.content.pm.PackageManager.PERMISSION_DENIED).when(mockContext)
                .checkCallingOrSelfPermission(android.Manifest.permission.MODIFY_PHONE_STATE);

        ArrayList<AvailableNetworkInfo> availableNetworks2 = new ArrayList<>();
        availableNetworks2.add(new AvailableNetworkInfo(subId, 2,
                new ArrayList<>(List.of("310210")), new ArrayList<>()));

        runUntilReady(
                () -> {
                    mONSProfileSelector.startProfileSelection(availableNetworks2,
                            new IUpdateAvailableNetworksCallback.Stub() {
                                @Override public void onComplete(int result) {}
                            });
                });

        ONSProfileSelector.LoggingUpdateNetworksCallback cbCarrier =
                (ONSProfileSelector.LoggingUpdateNetworksCallback) callbackField
                        .get(mONSProfileSelector);
        assertEquals(OnsMetricsStats.CALLER_CARRIER_APP, callerTypeField.get(cbCarrier));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testStartProfileSelection_telemetrySwitchInitialization() throws Exception {
        int subId = 5;
        initONSProfileSelector();

        doReturn(false).when(mSubscriptionManager).isActiveSubscriptionId(subId);
        doReturn(mMockEuiccManager).when(mMockEuiccManager).createForCardId(anyInt());
        doAnswer(invocation -> {
            setReady(true);
            return null;
        }).when(mMockEuiccManager).switchToSubscription(anyInt(), anyInt(), any());
        mONSProfileSelector.mEuiccManager = mMockEuiccManager;
        mONSProfileSelector.mTelephonyManager = mMockTelephonyManager;

        ArrayList<AvailableNetworkInfo> availableNetworks = new ArrayList<>();
        availableNetworks.add(new AvailableNetworkInfo(subId, 1,
                new ArrayList<>(List.of("310210")), new ArrayList<>()));
        Field networksField = ONSProfileSelector.class
                .getDeclaredField("mAvailableNetworkInfos");
        networksField.setAccessible(true);
        networksField.set(mONSProfileSelector, availableNetworks);

        ONSProfileSelector.LoggingUpdateNetworksCallback cb =
                mONSProfileSelector.new LoggingUpdateNetworksCallback(
                        new IUpdateAvailableNetworksCallback.Stub() {
                            @Override public void onComplete(int result) {}
                        }, OnsMetricsStats.CALLER_SYSTEM, -1, 0);

        Field field = ONSProfileSelector.class
                .getDeclaredField("mNetworkScanCallback");
        field.setAccessible(true);
        field.set(mONSProfileSelector, cb);

        mONSProfileSelector.mNetworkAvailableCallBackCpy.onNetworkAvailability(
                new ArrayList<>(List.of(createCellInfoLte(310, 210))));

        assertTrue(cb.mTelemetrySwitchOccurred);
        assertTrue(cb.mTelemetrySwitchStartTime > 0);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testStartProfileSelection_telemetrySwitchInitialization_noScan() throws Exception {
        int subId = 5;

        initONSProfileSelector();

        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(subId, 1, "310", "210", true, true, 1, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));
        addUiccCardInfo(List.of(createMockPortInfo("1", 0, 0, false)));

        doReturn(false).when(mSubscriptionManager).isActiveSubscriptionId(subId);
        doReturn(List.of(subscriptionInfo)).when(mSubscriptionManager)
                .getAvailableSubscriptionInfoList();
        doReturn(mMockEuiccManager).when(mMockEuiccManager).createForCardId(anyInt());
        doAnswer(invocation -> {
            setReady(true);
            return null;
        }).when(mMockEuiccManager).switchToSubscription(anyInt(), anyInt(), any());

        ArrayList<AvailableNetworkInfo> availableNetworks = new ArrayList<>();
        availableNetworks.add(
                new AvailableNetworkInfo(subId, 1, new ArrayList<>(), new ArrayList<>()));

        runUntilReady(() -> {
            mONSProfileSelector.mEuiccManager = mMockEuiccManager;
            mONSProfileSelector.updateOppSubs();
            mONSProfileSelector.startProfileSelection(availableNetworks,
                    new IUpdateAvailableNetworksCallback.Stub() {
                        @Override public void onComplete(int result) {}
                    });
        });

        Field callbackField = ONSProfileSelector.class
                .getDeclaredField("mNetworkScanCallback");
        callbackField.setAccessible(true);
        ONSProfileSelector.LoggingUpdateNetworksCallback cb =
                (ONSProfileSelector.LoggingUpdateNetworksCallback) callbackField
                        .get(mONSProfileSelector);

        assertTrue(cb.mTelemetrySwitchOccurred);
        assertTrue(cb.mTelemetrySwitchStartTime > 0);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testSubSwitchComplete_computesTelemetryLatency() throws Exception {
        initONSProfileSelector();
        ONSProfileSelector.LoggingUpdateNetworksCallback cb =
                mONSProfileSelector.new LoggingUpdateNetworksCallback(
                        new IUpdateAvailableNetworksCallback.Stub() {
                            @Override public void onComplete(int result) {}
                        }, OnsMetricsStats.CALLER_SYSTEM, -1, 0);

        cb.mTelemetrySwitchStartTime = android.os.SystemClock.elapsedRealtime() - 100;

        Field field = ONSProfileSelector.class
                .getDeclaredField("mNetworkScanCallback");
        field.setAccessible(true);
        field.set(mONSProfileSelector, cb);

        Field subIdField = ONSProfileSelector.class.getDeclaredField("mSubId");
        subIdField.setAccessible(true);
        subIdField.set(mONSProfileSelector, 5);

        android.content.Intent intent = new android.content.Intent();
        intent.putExtra("sequenceId", 1);
        intent.putExtra("subId", 5);

        runUntilReady(() -> {
            mONSProfileSelector.onSubSwitchComplete(intent);
        });

        assertTrue(cb.mTelemetrySwitchLatency >= 100);
    }
    @Test
    public void testGetMccMncCellInfoNr() {
        initONSProfileSelector();
        CellInfoNr nrInfo = org.mockito.Mockito.mock(CellInfoNr.class);
        android.telephony.CellIdentityNr nrIdentity = org.mockito.Mockito.
                mock(android.telephony.CellIdentityNr.class);
        doReturn(nrIdentity).when(nrInfo).getCellIdentity();
        doReturn("310").when(nrIdentity).getMccString();
        doReturn("210").when(nrIdentity).getMncString();

        assertEquals("310", mONSProfileSelector.getMcc(nrInfo));
        assertEquals("210", mONSProfileSelector.getMnc(nrInfo));
    }

    @Test
    public void testIsOpportunisticSub_Empty() {
        initONSProfileSelector();
        addOppSubscriptions(List.of());
        mONSProfileSelector.updateOppSubs();
        assertEquals(false, mONSProfileSelector.isOpportunisticSub(5));
    }

    @Test
    public void testHasOpportunisticSub_Empty() {
        initONSProfileSelector();
        ArrayList<AvailableNetworkInfo> availableNetworks = new ArrayList<>();
        assertEquals(false, mONSProfileSelector.hasOpportunisticSub(availableNetworks));

        availableNetworks.add(new AvailableNetworkInfo(5, 1, new ArrayList<>(), new ArrayList<>()));
        addOppSubscriptions(List.of());
        mONSProfileSelector.updateOppSubs();
        assertEquals(false, mONSProfileSelector.hasOpportunisticSub(availableNetworks));
    }

    @Test
    public void testGetOpportunisticSubInfo_Null() {
        initONSProfileSelector();
        addOppSubscriptions(List.of());
        mONSProfileSelector.updateOppSubs();
        assertEquals(null, mONSProfileSelector.getOpportunisticSubInfo(5));
    }

    @Test
    public void testComparators() {
        initONSProfileSelector();

        ONSProfileSelector.SortSubInfo sortSubInfo = mONSProfileSelector.new SortSubInfo();
        SubscriptionInfo sub1 = createMockSubInfo(1, 1, "310", "210", true, true, 1, 1);
        SubscriptionInfo sub2 = createMockSubInfo(2, 1, "310", "211", true, true, 1, 1);
        assertTrue(sortSubInfo.compare(sub1, sub2) < 0);
        assertTrue(sortSubInfo.compare(sub2, sub1) > 0);

        ONSProfileSelector.SortAvailableNetworks sortAvailNet =
                mONSProfileSelector.new SortAvailableNetworks();
        AvailableNetworkInfo net1 =
                new AvailableNetworkInfo(1, 1, new ArrayList<>(), new ArrayList<>());
        AvailableNetworkInfo net2 =
                new AvailableNetworkInfo(2, 1, new ArrayList<>(), new ArrayList<>());
        assertTrue(sortAvailNet.compare(net1, net2) < 0);

        ONSProfileSelector.SortAvailableNetworksInPriority sortPriority = mONSProfileSelector.
                new SortAvailableNetworksInPriority();
        AvailableNetworkInfo netHigh = new AvailableNetworkInfo(1,
                PRIORITY_HIGH, new ArrayList<>(), new ArrayList<>());
        AvailableNetworkInfo netLow = new AvailableNetworkInfo(2,
                android.telephony.AvailableNetworkInfo.PRIORITY_LOW,
                new ArrayList<>(), new ArrayList<>());
        assertTrue(sortPriority.compare(netHigh, netLow) < 0);
    }

    @Test
    public void testRetrieveBestSubscription_SortingBySignalLevel() throws Exception {
        initONSProfileSelector();
        android.telephony.CellInfoLte cell1 = org.mockito.Mockito.
                mock(android.telephony.CellInfoLte.class);
        android.telephony.CellInfoLte cell2 = org.mockito.Mockito.
                mock(android.telephony.CellInfoLte.class);

        android.telephony.CellSignalStrengthLte strength1 = org.mockito.Mockito.
                mock(android.telephony.CellSignalStrengthLte.class);
        android.telephony.CellSignalStrengthLte strength2 = org.mockito.Mockito.
                mock(android.telephony.CellSignalStrengthLte.class);

        doReturn(strength1).when(cell1).getCellSignalStrength();
        doReturn(1).when(strength1).getLevel();

        doReturn(strength2).when(cell2).getCellSignalStrength();
        doReturn(2).when(strength2).getLevel();

        android.telephony.CellIdentityLte id1 = org.mockito.Mockito.
                mock(android.telephony.CellIdentityLte.class);
        android.telephony.CellIdentityLte id2 = org.mockito.Mockito.
                mock(android.telephony.CellIdentityLte.class);
        doReturn(id1).when(cell1).getCellIdentity();
        doReturn("310").when(id1).getMccString();
        doReturn("210").when(id1).getMncString();

        doReturn(id2).when(cell2).getCellIdentity();
        doReturn("311").when(id2).getMccString();
        doReturn("480").when(id2).getMncString();

        List<CellInfo> results = new ArrayList<>();
        // Important: Adding them in arbitrary order so sorting is hit
        results.add(cell1);
        results.add(cell2);

        ArrayList<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<>(
            List.of(new AvailableNetworkInfo(5, PRIORITY_HIGH, List.of("311480"), List.of())));

        Field networksField = ONSProfileSelector.class.
                getDeclaredField("mAvailableNetworkInfos");
        networksField.setAccessible(true);
        networksField.set(mONSProfileSelector, availableNetworkInfos);

        int bestSub = mONSProfileSelector.retrieveBestSubscription(results);
        assertEquals(5, bestSub);
    }

    @Test
    public void testStartProfileSelection_ActiveSub_NoMccMnc() {
        initONSProfileSelector();
        SubscriptionInfo subscriptionInfo =
                createMockSubInfo(5, 1, "310", "210", true, true, 1, 0);
        addActiveSubscriptions(List.of(subscriptionInfo));
        addOppSubscriptions(List.of(subscriptionInfo));

        ArrayList<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<>(List.of(
                new AvailableNetworkInfo(5, PRIORITY_HIGH, List.of(), List.of())));
        runUntilReady(
                () -> {
                    mONSProfileSelector.updateOppSubs();
                    mONSProfileSelector.startProfileSelection(
                            availableNetworkInfos, mUpdateAvailableNetworksCallback);
                });

        assertEquals(TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS, mResult);
    }

    @Test
    public void testDump() throws Exception {
        initONSProfileSelector();

        ArrayList<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<>(List.of(
                new AvailableNetworkInfo(5, PRIORITY_HIGH, List.of(), List.of())));

        Field networksField = ONSProfileSelector.class
                .getDeclaredField("mAvailableNetworkInfos");
        networksField.setAccessible(true);
        networksField.set(mONSProfileSelector, availableNetworkInfos);

        java.io.StringWriter stringWriter = new java.io.StringWriter();
        java.io.PrintWriter printWriter = new java.io.PrintWriter(stringWriter);
        mONSProfileSelector.dump(java.io.FileDescriptor.in, printWriter, new String[0]);

        String output = stringWriter.toString();
        assertTrue(output.contains("ONSProfileSelector:"));
        assertTrue(output.contains("mAvailableNetworkInfos:"));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testLoggingSetOpptCallback_verifiesMetricsLogging() {
        initONSProfileSelector();
        StaticMockitoSession mockitoSession =
            ExtendedMockito.mockitoSession()
                .mockStatic(OnsMetricsStats.class)
                .startMocking();
        try {
            int testSubId = SubscriptionManager.DEFAULT_SUBSCRIPTION_ID;

            ArgumentCaptor<Consumer<Integer>> callbackCaptor =
                ArgumentCaptor.forClass(Consumer.class);
            doNothing().when(mSubscriptionManager).setPreferredDataSubscriptionId(
                    eq(testSubId), eq(false), any(), callbackCaptor.capture());

            mONSProfileSelector.selectProfileForData(testSubId, false, null);

            Consumer<Integer> callback = callbackCaptor.getAllValues().get(0);
            assertNotNull(callback);
            callback.accept(TelephonyManager.SET_OPPORTUNISTIC_SUB_SUCCESS);

            ExtendedMockito.verify(() ->
                OnsMetricsStats.logPreferredSubSwitch(
                    eq(OnsMetricsStats.PREFER_SWITCH_SUCCESS),      /* resultCode */
                    eq(OnsMetricsStats.CALLER_SYSTEM),              /* callerType */
                    eq(OnsMetricsStats.DIRECTION_CLEAR_PREFERRED),  /* direction */
                    eq(false),                                      /* isValidationRequested */
                    eq(-1),                                         /* carrierId */
                    anyLong(),                                      /* latencyMillis */
                    eq(0L),                                         /* validationLatencyMillis */
                    eq(OnsMetricsStats.LOGGING_SOURCE_MAINLINE)     /* loggingSource */
                )
            );
        } finally {
            mockitoSession.finishMocking();
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testLoggingUpdateNetworksCallback_verifiesMetricsLogging() {
        initONSProfileSelector();
        StaticMockitoSession mockitoSession =
            ExtendedMockito.mockitoSession()
                .mockStatic(OnsMetricsStats.class)
                .startMocking();
        try {
            mONSProfileSelector.startProfileSelection(null, null);

            ExtendedMockito.verify(() ->
                OnsMetricsStats.logUpdateAvailableNetworks(
                    eq(OnsMetricsStats.UPDATE_NET_INVALID_ARGUMENTS),/* resultCode */
                    eq(OnsMetricsStats.CALLER_SYSTEM),              /* callerType */
                    anyLong(),                                      /* latencyMillis */
                    eq(-1),                                         /* carrierId */
                    eq(false),                                      /* scanOccurred */
                    eq(0L),                                         /* scanLatencyMillis */
                    eq(OnsMetricsStats.BAND_UNKNOWN),               /* bandScanned */
                    eq(0),                                          /* cellsScanned */
                    eq(0),                                          /* cellsMatched */
                    eq(0L),                                         /* switchLatencyMillis */
                    eq(false),                                      /* switchOccurred */
                    eq(OnsMetricsStats.LOGGING_SOURCE_MAINLINE)     /* loggingSource */
                )
            );
        } finally {
            mockitoSession.finishMocking();
        }
    }


    @Test
    @EnableFlags(Flags.FLAG_ENABLE_ONS_TELEMETRY)
    public void testGetSimCarrierId_fallbackToOpportunistic() throws Exception {
        int subId = 5;
        SubscriptionInfo mockSubInfo = org.mockito.Mockito.mock(SubscriptionInfo.class);
        doReturn(subId).when(mockSubInfo).getSubscriptionId();
        doReturn(2).when(mockSubInfo).getCarrierId();

        doReturn(null).when(mSubscriptionManager).getActiveSubscriptionInfo(subId);
        doReturn(List.of(mockSubInfo)).when(mSubscriptionManager).getOpportunisticSubscriptions();

        initONSProfileSelector();
        mONSProfileSelector.updateOppSubs();

        java.lang.reflect.Method method = ONSProfileSelector.class
                .getDeclaredMethod("getSimCarrierId", int.class);
        method.setAccessible(true);
        int carrierId = (int) method.invoke(mONSProfileSelector, subId);

        assertEquals(2, carrierId);
    }
}

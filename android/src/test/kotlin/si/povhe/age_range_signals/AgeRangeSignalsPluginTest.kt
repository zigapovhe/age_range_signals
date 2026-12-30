package si.povhe.age_range_signals

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import com.google.android.play.agesignals.AgeSignalsException
import com.google.android.play.agesignals.model.AgeRangeSource
import com.google.android.play.agesignals.model.AgeSignalsStatus
import com.google.android.play.agesignals.model.ApplicableAgeFeature
import com.google.android.play.agesignals.model.SignificantChangeStatus
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import org.mockito.Mockito
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

internal class AgeRangeSignalsPluginTest {
    @Test
    fun initialize_returnsSuccess() {
        val plugin = AgeRangeSignalsPlugin()

        val call = MethodCall("initialize", null)
        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)
        plugin.onMethodCall(call, mockResult)

        Mockito.verify(mockResult).success(null)
    }

    @Test
    fun channelErrorCode_deviceNotSupported_isApiNotAvailable() {
        // Play 0.0.6 reports device types other than phones, foldables and
        // tablets as DEVICE_NOT_SUPPORTED (-11); handle it like a missing API.
        assertEquals(
            "API_NOT_AVAILABLE",
            AgeRangeSignalsPlugin().channelErrorCode(AgeSignalsException(-11)),
        )
    }

    @Test
    fun channelErrorCode_missingOrOldPlayStore_isPlayServicesError() {
        // Without the Play Store the manager still exists and every call fails
        // with PLAY_STORE_NOT_FOUND (-2). getApplicableAgeFeatures needs a
        // newer Play Store than the other calls, below which it fails with
        // PLAY_STORE_VERSION_OUTDATED (-6). Both are documented as
        // PlayServicesException.
        val plugin = AgeRangeSignalsPlugin()
        assertEquals("PLAY_SERVICES_ERROR", plugin.channelErrorCode(AgeSignalsException(-2)))
        assertEquals("PLAY_SERVICES_ERROR", plugin.channelErrorCode(AgeSignalsException(-6)))
    }

    @Test
    fun errorMessage_appNotFromPlay_saysWhyAndKeepsTheCode() {
        val message = AgeRangeSignalsPlugin().errorMessage(AgeSignalsException(-9), "fallback")

        assertTrue(message.contains("-9"), message)
        assertTrue(message.contains("wasn't installed from Google Play"), message)
    }

    @Test
    fun errorMessage_everyDocumentedCode_addsAnExplanation() {
        val plugin = AgeRangeSignalsPlugin()
        for (code in (-11..-1) + -100) {
            val exception = AgeSignalsException(code)
            val message = plugin.errorMessage(exception, "fallback")

            assertTrue(message.startsWith(exception.message!!), message)
            assertTrue(message.length > exception.message!!.length, message)
        }
    }

    @Test
    fun errorMessage_unknownCode_isPlaysOwnMessage() {
        val exception = AgeSignalsException(-42)

        assertEquals(
            exception.message,
            AgeRangeSignalsPlugin().errorMessage(exception, "fallback"),
        )
    }

    @Test
    fun errorMessage_otherExceptionWithoutMessage_isFallback() {
        assertEquals(
            "fallback",
            AgeRangeSignalsPlugin().errorMessage(RuntimeException(), "fallback"),
        )
    }

    // --- Applicable age features (Play 0.0.6) ---

    @Test
    fun buildMockApplicableFeaturesResult_noMockData_isMandatory() {
        // Mocked flows default to a user Play must share for, the same way
        // accessStatus defaults to shared, so eligibility-gated code runs.
        assertEquals(
            setOf(ApplicableAgeFeature.MANDATORY_SHARING),
            AgeRangeSignalsPlugin().buildMockApplicableFeaturesResult(null).features(),
        )
    }

    @Test
    fun buildMockApplicableFeaturesResult_mandatorySharingFalse_isEmpty() {
        val result = AgeRangeSignalsPlugin().buildMockApplicableFeaturesResult(
            mapOf("mandatorySharing" to false),
        )

        assertEquals(emptySet<Int>(), result.features())
    }

    @Test
    fun regulatoryFeatureNames_mandatorySharing_isDeclaredAgeRangeRequired() {
        assertEquals(
            listOf("declaredAgeRangeRequired"),
            AgeRangeSignalsPlugin().regulatoryFeatureNames(
                setOf(ApplicableAgeFeature.MANDATORY_SHARING),
            ),
        )
    }

    @Test
    fun regulatoryFeatureNames_dropsUnknownFeatures() {
        // A feature added in a later Play release must not be misreported as
        // one the plugin knows.
        assertEquals(
            emptyList<String>(),
            AgeRangeSignalsPlugin().regulatoryFeatureNames(setOf(2, 99)),
        )
    }

    @Test
    fun isEligibleForAgeFeatures_noManager_reportsApiNotAvailable() {
        // No engine and no activity. On a device the manager is never null
        // (a missing Play Store surfaces as -2 instead), so this pins the
        // defensive branch and that no activity is required.
        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)
        AgeRangeSignalsPlugin().onMethodCall(MethodCall("isEligibleForAgeFeatures", null), mockResult)

        Mockito.verify(mockResult).error(
            Mockito.eq("API_NOT_AVAILABLE"),
            Mockito.anyString(),
            Mockito.isNull(),
        )
    }

    @Test
    fun getRequiredRegulatoryFeatures_noManager_reportsApiNotAvailable() {
        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)
        AgeRangeSignalsPlugin().onMethodCall(
            MethodCall("getRequiredRegulatoryFeatures", null),
            mockResult,
        )

        Mockito.verify(mockResult).error(
            Mockito.eq("API_NOT_AVAILABLE"),
            Mockito.anyString(),
            Mockito.isNull(),
        )
    }

    // --- Mock data band logic (regression coverage for 0.6.0) ---

    @Test
    fun buildMockResult_noMockData_usesDefaultSupervised13to15() {
        val result = AgeRangeSignalsPlugin().buildMockResult(null)

        assertEquals(AgeRangeSource.TIER_B, result.ageRangeSource())
        assertEquals(13, result.ageLower())
        assertEquals(15, result.ageUpper())
    }

    @Test
    fun buildMockResult_partialMockOmittingAges_usesDefault13to15() {
        // toMap() always serializes ageLower/ageUpper (null when unset), so a mock
        // that sets only `status` arrives as ageLower=null, ageUpper=null. It must
        // fall back to the documented default band, not an open-ended 13/null band.
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "supervised", "ageLower" to null, "ageUpper" to null),
        )

        assertEquals(13, result.ageLower())
        assertEquals(15, result.ageUpper())
    }

    @Test
    fun buildMockResult_explicitLowerWithNullUpper_keepsOpenEndedTopBucket() {
        // An explicit lower bound with an omitted upper bound is the intentional
        // open-ended top bucket (e.g. 18+); ageUpper must stay null.
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "supervised", "ageLower" to 18, "ageUpper" to null),
        )

        assertEquals(18, result.ageLower())
        assertNull(result.ageUpper())
    }

    @Test
    fun buildMockResult_explicitBand_isHonored() {
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "supervised", "ageLower" to 16, "ageUpper" to 17),
        )

        assertEquals(16, result.ageLower())
        assertEquals(17, result.ageUpper())
    }

    @Test
    fun buildMockResult_verified_carriesTheOpenEndedAdultBand() {
        // The verdict is derived from the band, so a verified mock has to carry
        // one. Real Play reports the open-ended 18+ band for these users.
        val result = AgeRangeSignalsPlugin().buildMockResult(mapOf("status" to "verified"))

        assertEquals(AgeRangeSource.TIER_C, result.ageRangeSource())
        assertEquals(18, result.ageLower())
        assertNull(result.ageUpper())
    }

    @Test
    fun buildMockResult_verifiedWithExplicitLower_reportsOpenEnded18Plus() {
        // A real verified response carries the open-ended 18+ band; explicit
        // bounds apply to verified mocks, only the 13-15 default is
        // supervised/declared-specific.
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "verified", "ageLower" to 18),
        )

        assertEquals(18, result.ageLower())
        assertNull(result.ageUpper())
    }

    // --- Status to tier/change-status derivation ---

    @Test
    fun buildMockResult_pendingStatus_derivesTierBWithPendingChange() {
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "supervisedApprovalPending"),
        )

        assertEquals(AgeRangeSource.TIER_B, result.ageRangeSource())
        assertEquals(SignificantChangeStatus.PENDING, result.significantChangeStatus())
    }

    @Test
    fun buildMockResult_deniedStatus_derivesTierBWithDeclinedChange() {
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "supervisedApprovalDenied"),
        )

        assertEquals(AgeRangeSource.TIER_B, result.ageRangeSource())
        assertEquals(SignificantChangeStatus.DECLINED, result.significantChangeStatus())
    }

    @Test
    fun buildMockResult_declaredStatus_derivesTierA() {
        val result = AgeRangeSignalsPlugin().buildMockResult(mapOf("status" to "declared"))

        assertEquals(AgeRangeSource.TIER_A, result.ageRangeSource())
        // Self-declared users have an age band but no install id.
        assertEquals(13, result.ageLower())
        assertNull(result.installId())
    }

    @Test
    fun buildMockResult_unknownStatus_leavesSignalsUnset() {
        val result = AgeRangeSignalsPlugin().buildMockResult(mapOf("status" to "unknown"))

        assertNull(result.ageRangeSource())
        assertNull(result.significantChangeStatus())
        assertNull(result.ageLower())
        assertNull(result.installId())
    }

    @Test
    fun buildMockResult_explicitTier_winsOverStatus() {
        // A mock pinning the tier is authoritative; the status shorthand only
        // fills in what was not stated explicitly.
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "verified", "ageRangeSource" to "tierD"),
        )

        assertEquals(AgeRangeSource.TIER_D, result.ageRangeSource())
    }

    @Test
    fun buildMockResult_explicitChangeStatus_isHonored() {
        val result = AgeRangeSignalsPlugin().buildMockResult(
            mapOf("status" to "supervised", "significantChangeStatus" to "approved"),
        )

        assertEquals(AgeRangeSource.TIER_B, result.ageRangeSource())
        assertEquals(SignificantChangeStatus.APPROVED, result.significantChangeStatus())
    }

    // --- Access request mocking (new in 0.0.4) ---

    @Test
    fun buildMockAccessResult_defaultsToShared() {
        val result = AgeRangeSignalsPlugin().buildMockAccessResult(null)

        assertEquals(AgeSignalsStatus.SHARED, result.ageSignalsStatus())
    }

    @Test
    fun buildMockAccessResult_explicitStatus_isHonored() {
        val plugin = AgeRangeSignalsPlugin()

        val notShared = plugin.buildMockAccessResult(mapOf("accessStatus" to "notShared"))
        assertEquals(AgeSignalsStatus.NOT_SHARED, notShared.ageSignalsStatus())

        val verification =
            plugin.buildMockAccessResult(mapOf("accessStatus" to "verificationRequired"))
        assertEquals(AgeSignalsStatus.VERIFICATION_REQUIRED, verification.ageSignalsStatus())

        // "unknown" round-trips through UNSPECIFIED rather than falling into
        // the shared default.
        val unknown = plugin.buildMockAccessResult(mapOf("accessStatus" to "unknown"))
        assertEquals(AgeSignalsStatus.UNSPECIFIED, unknown.ageSignalsStatus())
    }

    @Test
    fun requestAgeSignalsAccess_withoutActivity_reportsPresentationContextUnavailable() {
        val plugin = AgeRangeSignalsPlugin()
        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)

        plugin.onMethodCall(MethodCall("requestAgeSignalsAccess", null), mockResult)

        Mockito.verify(mockResult).error(
            Mockito.eq("PRESENTATION_CONTEXT_UNAVAILABLE"),
            Mockito.anyString(),
            Mockito.isNull(),
        )
    }

    @Test
    fun requestAgeSignalsAccess_withActivityButNoManager_reportsApiNotAvailable() {
        val plugin = AgeRangeSignalsPlugin()
        val binding = Mockito.mock(ActivityPluginBinding::class.java)
        Mockito.`when`(binding.activity).thenReturn(Mockito.mock(Activity::class.java))
        plugin.onAttachedToActivity(binding)

        val mockResult: MethodChannel.Result = Mockito.mock(MethodChannel.Result::class.java)
        plugin.onMethodCall(MethodCall("requestAgeSignalsAccess", null), mockResult)

        Mockito.verify(mockResult).error(
            Mockito.eq("API_NOT_AVAILABLE"),
            Mockito.anyString(),
            Mockito.isNull(),
        )
    }

    @Test
    fun accessStatusName_mapsEveryKnownValueAndFallsBackToUnknown() {
        val plugin = AgeRangeSignalsPlugin()

        assertEquals("shared", plugin.accessStatusName(AgeSignalsStatus.SHARED))
        assertEquals("notShared", plugin.accessStatusName(AgeSignalsStatus.NOT_SHARED))
        assertEquals(
            "verificationRequired",
            plugin.accessStatusName(AgeSignalsStatus.VERIFICATION_REQUIRED),
        )
        assertEquals("unknown", plugin.accessStatusName(AgeSignalsStatus.UNSPECIFIED))
        assertEquals("unknown", plugin.accessStatusName(null))
    }

    // --- Mock data is refused outside debuggable builds ---

    @Test
    fun isDebuggable_readsTheFlagOffTheApplicationInfo() {
        // The bit-mask is what stands between FakeAgeSignalsManager and a
        // shipped release, so assert the read itself rather than boolean AND.
        val plugin = AgeRangeSignalsPlugin()

        assertTrue(plugin.isDebuggable(contextWithFlags(ApplicationInfo.FLAG_DEBUGGABLE)))
        assertFalse(plugin.isDebuggable(contextWithFlags(0)))
        // A release build still carries other flags; only the debuggable bit
        // may satisfy the check.
        assertFalse(plugin.isDebuggable(contextWithFlags(ApplicationInfo.FLAG_INSTALLED)))
        assertTrue(
            plugin.isDebuggable(
                contextWithFlags(ApplicationInfo.FLAG_INSTALLED or ApplicationInfo.FLAG_DEBUGGABLE),
            ),
        )
    }

    private fun contextWithFlags(flags: Int): Context {
        val info = ApplicationInfo().apply { this.flags = flags }
        val context = Mockito.mock(Context::class.java)
        Mockito.`when`(context.applicationInfo).thenReturn(info)
        return context
    }
}

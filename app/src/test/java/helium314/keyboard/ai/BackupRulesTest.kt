// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import helium314.keyboard.latin.R
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * What Android's own backup takes of the keyboard, and what it leaves on the phone.
 *
 * The rules are read here by Android's own code, the same that reads them on a phone, so a rule that Android
 * understands differently from how it was meant shows up as a failure. The code is not public, hence the detours.
 */
@RunWith(RobolectricTestRunner::class)
class BackupRulesTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    // On a phone the app keeps its files in the very folder Android backs up. The test phone gives the app
    // another one, so the places are looked up in the folder the backup reads.
    private val backedUp: Context = ReflectionHelpers.callInstanceMethod(context, "createCredentialProtectedStorageContext")

    /** Android's reading of the rules: the paths it passes over, and the only ones it would take if any were named. */
    private class Rules(val passedOver: Set<String>, val onlyThese: Map<String, *>) {
        /** Android walks the folders from the top and does not enter one it was told to pass over. */
        fun leaveOut(file: File) = generateSequence(file.canonicalFile) { it.parentFile }.any { it.path in passedOver }
    }

    /** [destination] is empty before Android 12, which knew one kind of backup only. */
    private fun rules(vararg destination: Int): Rules {
        val scheme = ReflectionHelpers.callConstructor(
            Class.forName("android.app.backup.FullBackup\$BackupScheme"),
            ClassParameter.from(Context::class.java, context),
            *destination.map { ClassParameter.from(Int::class.javaPrimitiveType, it) }.toTypedArray(),
        )
        val passedOver = ReflectionHelpers.callInstanceMethod<Collection<Any>>(scheme, "maybeParseAndGetCanonicalExcludePaths")
        val onlyThese = ReflectionHelpers.callInstanceMethod<Map<String, *>>(scheme, "maybeParseAndGetCanonicalIncludePaths")
        return Rules(passedOver.map { ReflectionHelpers.callInstanceMethod<String>(it, "getPath") }.toSet(), onlyThese)
    }

    /** The rules file that the app's manifest names in [attribute]. */
    private fun namedInManifest(attribute: String): Int {
        val manifest = context.assets.openXmlResourceParser("AndroidManifest.xml")
        while (manifest.next() != XmlPullParser.END_DOCUMENT)
            if (manifest.eventType == XmlPullParser.START_TAG && manifest.name == "application")
                return manifest.getAttributeResourceValue("http://schemas.android.com/apk/res/android", attribute, 0)
        return 0
    }

    private fun settingsFile(name: String, of: Context = backedUp): File =
        ReflectionHelpers.callInstanceMethod(of, "getSharedPreferencesPath", ClassParameter.from(String::class.java, name))

    // each place is named the way the code that writes there names it

    private fun staysOnThePhone() = listOf(
        File(backedUp.filesDir, SPEECH_MODELS_DIR),
        File(backedUp.filesDir, LLM_MODELS_DIR),
        settingsFile(AiPrefs.FILE),
        settingsFile(LocalLlm.SETTINGS_FILE),
        backedUp.getDatabasePath(Database.NAME),
        File(backedUp.filesDir, "clipboard"),
        File(backedUp.filesDir, "temp_clip"),
        File(backedUp.filesDir, context.getString(R.string.gesture_data_directory)),
    )

    private fun isCopied() = listOf(
        settingsFile(context.packageName + "_preferences", context.createDeviceProtectedStorageContext()),
        File(backedUp.filesDir, "UserHistoryDictionary.en-US.dict"),
        File(backedUp.filesDir, "blacklists"),
        File(backedUp.filesDir, "dicts"),
        File(DeviceProtectedUtils.getFilesDir(context), "layouts"),
    )

    private fun check(rules: Rules) {
        assertTrue("nothing is singled out, so whatever is not left out is copied: ${rules.onlyThese}", rules.onlyThese.isEmpty())
        staysOnThePhone().forEach { assertTrue("must stay on the phone: $it\npassed over: ${rules.passedOver}", rules.leaveOut(it)) }
        isCopied().forEach { assertFalse("must be copied: $it\npassed over: ${rules.passedOver}", rules.leaveOut(it)) }
    }

    /** The test phone forgets which file the manifest names for Android 12 and newer, so it is told what the manifest says. */
    private fun rulesOfAndroid12(destination: Int): Rules {
        ReflectionHelpers.setField(context.applicationInfo, "dataExtractionRulesRes", namedInManifest("dataExtractionRules"))
        return rules(destination)
    }

    @Test fun `the manifest names both files of rules`() {
        assertEquals(R.xml.data_extraction_rules, namedInManifest("dataExtractionRules"))
        assertEquals(R.xml.backup_rules, namedInManifest("fullBackupContent"))
    }

    @Test fun `the copy in the Google account leaves out the models, the frog's settings and whatever was copied or swiped`() =
        check(rulesOfAndroid12(CLOUD))

    @Test fun `a direct move to a new phone leaves out the same`() = check(rulesOfAndroid12(NEW_PHONE))

    @Config(sdk = [28])
    @Test fun `Android 11 and older read a file of their own, and it says the same`() = check(rules())

    private companion object {
        // android.app.backup.BackupAnnotations.BackupDestination
        const val CLOUD = 0
        const val NEW_PHONE = 1
    }
}

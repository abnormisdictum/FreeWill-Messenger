package freewill.radio

import android.content.Intent
import android.telephony.SmsManager
import freewill.contracts.Trouble

/** What Android's [code] for a text that didn't go means. */
internal fun textTrouble(code: Int, answer: Intent) = Trouble(
    "code $code, from the radio ${answer.getIntExtra("errorCode", 0)}",
    when (code) {
        SmsManager.RESULT_ERROR_RADIO_OFF -> "The phone is in flight mode, or this SIM is off."
        SmsManager.RESULT_ERROR_NO_SERVICE -> "There is no network for this SIM."
        else -> null
    },
)

/** What Android's [code] for a message with pictures that didn't go or come means. */
internal fun letterTrouble(code: Int, answer: Intent) = Trouble(
    "code $code (${LETTER_CODES[code] ?: "unknown"}), status ${answer.getIntExtra(SmsManager.EXTRA_MMS_HTTP_STATUS, 0)} from the phone company",
    when (code) {
        SmsManager.MMS_ERROR_DATA_DISABLED -> "Mobile data is off for this SIM, and messages with pictures need it."
        SmsManager.MMS_ERROR_NO_DATA_NETWORK, SmsManager.MMS_ERROR_UNABLE_CONNECT_MMS -> "This SIM got no connection for messages with pictures."
        SmsManager.MMS_ERROR_INVALID_APN, SmsManager.MMS_ERROR_CONFIGURATION_ERROR -> "The phone has no settings for messages with pictures for this SIM. They are in Android’s settings, under access point names."
        SmsManager.MMS_ERROR_MMS_DISABLED_BY_CARRIER -> "The phone company has switched off messages with pictures for this SIM."
        SmsManager.MMS_ERROR_HTTP_FAILURE -> "The phone company refused the message with pictures."
        else -> null
    },
)

private val LETTER_CODES = mapOf(
    SmsManager.MMS_ERROR_UNSPECIFIED to "no reason given", SmsManager.MMS_ERROR_INVALID_APN to "wrong access point", SmsManager.MMS_ERROR_UNABLE_CONNECT_MMS to "no connection",
    SmsManager.MMS_ERROR_HTTP_FAILURE to "refused by the phone company", SmsManager.MMS_ERROR_IO_ERROR to "the file can't be read or written", SmsManager.MMS_ERROR_RETRY to "try again",
    SmsManager.MMS_ERROR_CONFIGURATION_ERROR to "no settings", SmsManager.MMS_ERROR_NO_DATA_NETWORK to "no data network", SmsManager.MMS_ERROR_INVALID_SUBSCRIPTION_ID to "no such SIM",
    SmsManager.MMS_ERROR_INACTIVE_SUBSCRIPTION to "SIM not active", SmsManager.MMS_ERROR_DATA_DISABLED to "mobile data off", SmsManager.MMS_ERROR_MMS_DISABLED_BY_CARRIER to "switched off by the phone company",
)

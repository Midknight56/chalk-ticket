package com.midknightltd.chalkticket.data

import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload

/*
 * Spec C 16.A7 (line 3441): the yes at Send is bound to the exact text shown. A saved job keeps the receipt of that
 * text (the kit's digest of the account, the feature, the text and the files). When the job runs it builds its text
 * again; if that text is no longer the same (the garment changed, an earlier fitting changed, another account), the
 * sheet shows again before anything goes up. A job with no receipt (from an older build) is asked about too.
 */

private fun key(jobId: String) = "job.receipt.$jobId"

/** Keeps the receipt of the text the person said Send to, for the job that will send it later. */
internal fun Core.keepJobReceipt(jobId: String, payload: Payload) = env.prefs.putString(key(jobId), whatGoesUp.receipt(payload))

/** True when the person's yes is held for this job and exactly this [payload]. Never asks. */
internal fun Core.jobHasYes(jobId: String, payload: Payload) = env.prefs.getString(key(jobId)) == whatGoesUp.receipt(payload)

/** True when [payload] is the text approved for this job, or the person says Send to it on a new sheet now. */
internal suspend fun Core.jobStillApproved(jobId: String, payload: Payload): Boolean {
    if (jobHasYes(jobId, payload)) return true
    if (whatGoesUp.ask(payload, alwaysAsk = true) != Decision.SEND) return false
    keepJobReceipt(jobId, payload)
    saveRaw({ it.copy(lastSent = SentRecord(payload.feature, payload.text, payload.totalBytes, now())) })
    return true
}

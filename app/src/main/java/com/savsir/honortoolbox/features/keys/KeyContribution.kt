package com.savsir.honortoolbox.features.keys

import com.savsir.honortoolbox.data.KeyDatabase
import com.savsir.honortoolbox.data.Tweak
import java.net.URLEncoder

/** A prefilled "new issue" link; [includesData] is false when the keys did not fit and the file must be attached. */
data class IssueLink(val url: String, val includesData: Boolean)

/**
 * Builds the GitHub "new issue" link that proposes keys found with the setting hunter, so sharing
 * one no longer means exporting a file and opening a pull request by hand. The user sees and sends
 * the issue on GitHub; nothing is posted from the app.
 */
object KeyContribution {

    /** Browsers and GitHub start to fail past about 8 KB of URL. */
    private const val MAX_URL = 7_500

    /**
     * [repo] is "owner/name"; [deviceLines] describe the phone, e.g. "Model: BKQ-N49", and are
     * listed in the issue so maintainers know where the keys were tested.
     */
    fun issueLink(repo: String, tweaks: List<Tweak>, deviceLines: List<String>, appVersion: String): IssueLink {
        require(tweaks.isNotEmpty())
        val title = if (tweaks.size == 1) "New key: ${tweaks.single().title}" else "New keys: ${tweaks.size} settings"
        val head = buildString {
            append("Found with the setting hunter in Honor Toolbox $appVersion.\n\n")
            deviceLines.forEach { append("- ").append(it).append('\n') }
            append('\n')
        }
        val tail = "\n<!-- What does each setting do, and how did you test it? -->\n"
        val withData = head + "```json\n" + KeyDatabase.serialize(tweaks) + "\n```\n" + tail
        val full = url(repo, title, withData)
        if (full.length <= MAX_URL) return IssueLink(full, includesData = true)
        val noData = head + "The keys are too long for a link: attach the file from " +
            "*Advanced tools > Settings list > Share what I found* to this issue.\n" + tail
        return IssueLink(url(repo, title, noData), includesData = false)
    }

    internal fun url(repo: String, title: String, body: String): String =
        "https://github.com/$repo/issues/new?title=${encode(title)}&body=${encode(body)}"

    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

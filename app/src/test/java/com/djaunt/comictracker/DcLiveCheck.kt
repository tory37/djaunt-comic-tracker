package com.djaunt.comictracker

import com.djaunt.comictracker.data.BuiltInLists
import com.djaunt.comictracker.data.DcSearch
import com.djaunt.comictracker.model.Issues
import com.djaunt.comictracker.model.ListFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Looks up a sample of each built-in list's issues on the real DC Universe Infinite search, to
 * see how well issues are matched. It asks DC's servers, slowly, so it only runs when asked:
 * DC_LIVE=<issues per list> ./gradlew testDebugUnitTest --tests '*DcLiveCheck*'
 * or, for one issue, DC_LIVE_ISSUE='new-52|O.M.A.C. #1' ./gradlew testDebugUnitTest --tests '*DcLiveCheck*'
 * The results are in app/build/dc-live-check.txt.
 */
class DcLiveCheck {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun oneIssue() = runBlocking {
        val which = System.getenv("DC_LIVE_ISSUE")
        assumeTrue("set DC_LIVE_ISSUE to run", !which.isNullOrBlank() && '|' in which)
        val (id, issue) = which!!.split('|', limit = 2)
        val list = ListFormat.parse(File("src/main/assets/lists/$id.txt").readText())
        val item = list.items.first { issue in Issues.of(it) }
        val book = DcSearch(tmp.root).find(id, list, item, issue)
        val line = "$id\t$issue\t${item.title}\t${book?.let { "${it.slug}/${it.uuid}" } ?: "NOT FOUND"}\n"
        File("build/dc-live-check.txt").writeText(line)
        println(line)
    }

    @Test
    fun sampleOfEachList() = runBlocking {
        val perList = System.getenv("DC_LIVE")?.toIntOrNull()
        assumeTrue("set DC_LIVE to run", perList != null && perList > 0)
        val dc = DcSearch(tmp.root)
        val out = StringBuilder()
        var found = 0
        var total = 0
        for (id in BuiltInLists.ids) {
            val list = ListFormat.parse(File("src/main/assets/lists/$id.txt").readText())
            val issues = list.items.flatMap { item -> Issues.of(item).map { item to it } }
            val step = (issues.size / perList!!).coerceAtLeast(1)
            for ((item, issue) in issues.filterIndexed { i, _ -> i % step == step / 2 }.take(perList)) {
                val book = dc.find(id, list, item, issue)
                total++
                if (book != null) found++
                out.appendLine("$id\t$issue\t${item.title}\t${book?.let { "${it.slug}/${it.uuid}" } ?: "NOT FOUND"}")
            }
        }
        out.appendLine("$found of $total found")
        File("build/dc-live-check.txt").writeText(out.toString())
        println(out)
    }
}

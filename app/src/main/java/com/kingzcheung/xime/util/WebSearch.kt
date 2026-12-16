package com.kingzcheung.xime.util

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * 拿一段文字去别的应用里搜（用户 12-06）：分词页底部的「搜索」和剪贴板单条展开的「搜索」
 * 都是跳到浏览器/搜索应用去，不是跳到剪贴板自己的搜索框。剪贴板主页下方那个搜索框不动。
 */
object WebSearch {
    fun launch(context: Context, text: String) {
        val query = text.trim().replace(Regex("\\s+"), " ")
        if (query.isEmpty()) return
        // 太长的正文不适合当关键词：取前 200 字，剩下的交给搜索页去补。
        val keyword = if (query.length > 200) query.substring(0, 200) else query
        val attempts = listOf(
            // 系统搜索：让用户自己选的搜索应用/浏览器接手（小米、Chrome、夸克都注册了这个）。
            Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, keyword),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.baidu.com/s?wd=" + Uri.encode(keyword))),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.bing.com/search?q=" + Uri.encode(keyword))),
        )
        for (intent in attempts) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // 没有能接这个 intent 的应用，换下一条。
            } catch (_: SecurityException) {
                // 被系统拦了也别崩键盘，换下一条。
            }
        }
        Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
    }

    /** 识别到的链接直接在浏览器打开：没有写协议的（www.xxx、b23.tv/xxx）补上 https。 */
    fun openLink(context: Context, link: String) {
        val raw = link.trim()
        if (raw.isEmpty()) return
        val url = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else "https://$raw"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    /** 识别到的号码跳到拨号界面并填好号码（只拨号盘，不直接呼出）。 */
    fun dial(context: Context, number: String) {
        val digits = number.trim()
        if (digits.isEmpty()) return
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", digits, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "没有可用的拨号应用", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, "没有可用的拨号应用", Toast.LENGTH_SHORT).show()
        }
    }
}

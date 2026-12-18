package com.kingzcheung.xime.clipboard

/** 右滑收藏进来的内置分组（用户 12-06：原来叫「常用语」，改成「收藏」）。 */
const val CLIPBOARD_FAVORITE_GROUP = "收藏"

/** 旧版内置分组名：读到它就地改名，右滑收藏和已有的记录都不会丢。 */
internal const val CLIPBOARD_LEGACY_PHRASES_GROUP = "常用语"

/** A group the user made (常用语, 工作 …). Records in a group are kept but not fixed (not moved to the top). */
data class ClipboardGroup(val id: String, val name: String)

/**
 * The user's groups in tab order, the group each record is in (record key → group id; one group per
 * record), and the built-in categories hidden from the tab row.
 */
data class ClipboardGroupState(
    val groups: List<ClipboardGroup> = emptyList(),
    val members: Map<String, String> = emptyMap(),
    val hidden: Set<ClipboardFilter> = emptySet(),
    val tabOrder: List<String> = emptyList(),
    /**
     * 分组里记录的顺序（用户 11-14：自定义分组里想给条目排序）：group id → record keys in the order the
     * user dragged them to. A group never sorted has none and keeps newest first.
     */
    val recordOrder: Map<String, List<String>> = emptyMap(),
    /**
     * 收藏分组里、只在收藏里出现的记录（用户 12-06）：在主页删掉的收藏记录留在这里，
     * 收藏里新建的文字也只在这里，两者都不出现在「全部」和各个分类里，只能在收藏里删。
     */
    val homeHidden: Set<String> = emptySet(),
    /** 分组也能像自带分类一样关掉（用户 12-06）：收藏在先，自建分组同样适用。 */
    val hiddenGroups: Set<String> = emptySet(),
) {
    fun groupOf(key: String): ClipboardGroup? = members[key]?.let { id -> groups.firstOrNull { it.id == id } }
    fun count(groupId: String): Int = members.values.count { it == groupId }
    /** 只在收藏里出现的记录（主页已经删掉、或是在收藏里新建的）。 */
    fun isHomeHidden(key: String): Boolean = key in homeHidden

    /**
     * 用户自己建的分组，不含内置的「收藏」（用户 12-10）：收藏和自带分类一样是内置的，
     * 设置页「剪贴板分组」后面那个「N 个」、记录菜单里的「放入分组」都只算这些。
     */
    val ownGroups: List<ClipboardGroup> get() = groups.filterNot { it.name == CLIPBOARD_FAVORITE_GROUP }

    fun withGroup(group: ClipboardGroup) = copy(groups = groups + group)
    fun renamed(id: String, name: String) = copy(groups = groups.map { if (it.id == id) it.copy(name = name) else it })
    /** The records stay in the clipboard (in 全部); only the group goes. */
    fun withoutGroup(id: String) = copy(groups = groups.filterNot { it.id == id }, members = members.filterValues { it != id },
        tabOrder = tabOrder - "group:$id", recordOrder = recordOrder - id, hiddenGroups = hiddenGroups - id,
        homeHidden = homeHidden - members.filterValues { it == id }.keys)
    /** Null [groupId] takes the records out of their group. A record that leaves a group leaves its order too. */
    fun assigned(keys: Collection<String>, groupId: String?): ClipboardGroupState {
        val next = if (groupId == null || groups.none { it.id == groupId }) members - keys.toSet()
            else members + keys.associateWith { groupId }
        // 取消收藏（或分组被删）就回到主页：不再「只在收藏里」。
        val home = homeHidden - keys.filter { it !in next.keys }.toSet()
        return copy(members = next, homeHidden = home,
            recordOrder = recordOrder.mapValues { (group, order) -> order.filter { next[it] == group } }
            .filterValues { it.isNotEmpty() })
    }
    /** 主页上删除收藏记录：记录留在收藏里，只不再出现在主页。 */
    fun hiddenFromHome(keys: Collection<String>): ClipboardGroupState =
        copy(homeHidden = homeHidden + keys.filter { it in members })
    /** 回到主页（在收藏里删掉时也清掉这条标记）。 */
    fun shownOnHome(keys: Collection<String>): ClipboardGroupState = copy(homeHidden = homeHidden - keys.toSet())
    /** The order the user dragged group [groupId]'s records to; only its own records are kept. */
    fun withRecordOrder(groupId: String, keys: List<String>): ClipboardGroupState {
        val order = keys.distinct().filter { members[it] == groupId }
        return copy(recordOrder = if (order.isEmpty()) recordOrder - groupId else recordOrder + (groupId to order))
    }
    /** Group [groupId]'s [cards] in the user's order; records put in since come first, as they were (newest first). */
    internal fun inRecordOrder(groupId: String, cards: List<ClipboardCard>): List<ClipboardCard> {
        val order = recordOrder[groupId]?.withIndex()?.associate { it.value to it.index } ?: return cards
        val (added, sorted) = cards.partition { it.key !in order }
        return added + sorted.sortedBy { order.getValue(it.key) }
    }
    /** Records that got a new id (put back from the saved 收藏): their membership and dragged order follow them. */
    fun remapped(keys: Map<String, String>): ClipboardGroupState {
        if (keys.isEmpty()) return this
        fun key(old: String) = keys[old] ?: old
        return copy(members = members.mapKeys { key(it.key) },
            homeHidden = homeHidden.mapTo(mutableSetOf(), ::key),
            recordOrder = recordOrder.mapValues { (_, order) -> order.map(::key).distinct() })
    }
    fun withHidden(filter: ClipboardFilter, hide: Boolean) = copy(hidden =
        if (filter == ClipboardFilter.ALL) hidden else if (hide) hidden + filter else hidden - filter)

    /** 关掉一个分组：它的标签不显示，记录仍在「全部」里（收藏的记录只在收藏里，见 [homeHidden]）。 */
    fun withHiddenGroup(groupId: String, hide: Boolean) = copy(hiddenGroups =
        if (hide) hiddenGroups + groupId else hiddenGroups - groupId)

    /** Resolve by stable keys, retaining hidden categories and appending new groups or categories. */
    internal fun sortableTabs(order: List<String> = tabOrder): List<ClipboardTab> {
        val remaining = linkedMapOf<String, ClipboardTab>()
        ClipboardFilter.entries.filterNot { it == ClipboardFilter.ALL }.forEach { remaining[it.name] = ClipboardTab.Category(it) }
        groups.forEach { group -> ClipboardTab.Group(group).let { remaining[it.key] = it } }
        return buildList {
            order.forEach { remaining.remove(it)?.let(::add) }
            addAll(remaining.values)
        }
    }

    internal fun reordered(order: List<String>): ClipboardGroupState {
        val tabs = sortableTabs(order)
        return copy(tabOrder = tabs.map { it.key }, groups = tabs.filterIsInstance<ClipboardTab.Group>().map { it.group })
    }
}

/** One tab of the board: a built-in category or one of the user's groups. */
sealed interface ClipboardTab {
    val key: String
    val label: String
    data class Category(val filter: ClipboardFilter) : ClipboardTab {
        override val key: String get() = filter.name
        override val label: String get() = filter.label
    }
    data class Group(val group: ClipboardGroup) : ClipboardTab {
        override val key: String get() = "group:${group.id}"
        override val label: String get() = group.name
    }
}

/** 全部 stays first. Settings and the board use the same order, including after hide / show. */
internal fun clipboardTabs(state: ClipboardGroupState): List<ClipboardTab> =
    listOf(ClipboardTab.Category(ClipboardFilter.ALL)) + state.sortableTabs().filterNot {
        (it is ClipboardTab.Category && (it.filter in state.hidden ||
            (it.filter == ClipboardFilter.UNGROUPED && state.groups.isEmpty()))) ||
            (it is ClipboardTab.Group && it.group.id in state.hiddenGroups)
    }

/**
 * 主页（「全部」和自带分类）看不到「只在收藏里」的记录（用户 12-06）：在主页删掉的收藏记录、
 * 以及在收藏里新建的文字，都只在收藏分组里出现。
 */
internal fun clipboardMatches(card: ClipboardCard, tab: ClipboardTab, state: ClipboardGroupState): Boolean = when (tab) {
    is ClipboardTab.Category -> if (card.key in state.homeHidden) false
        else if (tab.filter == ClipboardFilter.UNGROUPED) card.key !in state.members
        else clipboardMatches(card, tab.filter)
    is ClipboardTab.Group -> state.members[card.key] == tab.group.id
}

/** The tab shown for [current]: a renamed group keeps its tab; a deleted group or hidden category falls back to 全部. */
internal fun List<ClipboardTab>.resolve(current: ClipboardTab): ClipboardTab =
    firstOrNull { it.key == current.key } ?: firstOrNull() ?: current

/** One release changes at most one tab, as with the built-in categories alone. */
internal fun List<ClipboardTab>.afterSwipe(current: ClipboardTab, delta: Int): ClipboardTab {
    if (isEmpty()) return current
    val index = indexOfFirst { it.key == current.key }.coerceAtLeast(0)
    return this[(index + delta).coerceIn(0, lastIndex)]
}

internal const val CLIPBOARD_GROUP_NAME_MAX = 10

internal fun cleanClipboardGroupName(name: String): String = name.filterNot { it.isISOControl() }.trim()

/** Null when [name] can be used (for a new group, or for group [renaming]); otherwise why not. */
internal fun clipboardGroupNameError(name: String, groups: List<ClipboardGroup>, renaming: String? = null): String? {
    val clean = cleanClipboardGroupName(name)
    return when {
        clean.isEmpty() -> "请输入分组名称"
        clean.codePointCount(0, clean.length) > CLIPBOARD_GROUP_NAME_MAX -> "分组名称最多 $CLIPBOARD_GROUP_NAME_MAX 个字"
        ClipboardFilter.entries.any { it.label == clean } -> "「$clean」是自带分类"
        groups.any { it.id != renaming && it.name == clean } -> "已经有「$clean」分组"
        else -> null
    }
}

/** Preference values: groups as "id\tname" lines in tab order, members as "groupId\trecordKey". */
internal object ClipboardGroupCodec {
    fun encodeGroups(groups: List<ClipboardGroup>): String = groups.joinToString("\n") { "${it.id}\t${it.name}" }

    fun decodeGroups(raw: String?): List<ClipboardGroup> = raw.orEmpty().lineSequence().mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0) null else ClipboardGroup(line.substring(0, tab), cleanClipboardGroupName(line.substring(tab + 1)))
            .takeIf { it.name.isNotEmpty() }
    }.distinctBy { it.id }.toList()

    fun encodeMembers(members: Map<String, String>): Set<String> = members.mapTo(mutableSetOf()) { (key, group) -> "$group\t$key" }

    /** Members of groups that no longer exist are dropped. */
    fun decodeMembers(raw: Set<String>?, groups: List<ClipboardGroup>): Map<String, String> {
        val ids = groups.mapTo(mutableSetOf()) { it.id }
        return raw.orEmpty().mapNotNull { entry ->
            val tab = entry.indexOf('\t')
            if (tab <= 0 || tab == entry.lastIndex) null else (entry.substring(tab + 1) to entry.substring(0, tab))
        }.filter { it.second in ids }.toMap()
    }

    /** Record order as "groupId\trecordKey" lines, each group's records in order. */
    fun encodeRecordOrder(order: Map<String, List<String>>): String =
        order.flatMap { (group, keys) -> keys.map { "$group\t$it" } }.joinToString("\n")

    /** Orders of groups that no longer exist are dropped. */
    fun decodeRecordOrder(raw: String?, groups: List<ClipboardGroup>): Map<String, List<String>> {
        val ids = groups.mapTo(mutableSetOf()) { it.id }
        val order = linkedMapOf<String, MutableList<String>>()
        raw.orEmpty().lineSequence().forEach { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0 || tab == line.lastIndex) return@forEach
            val group = line.substring(0, tab)
            if (group in ids) order.getOrPut(group) { mutableListOf() }.add(line.substring(tab + 1))
        }
        return order
    }

    fun decodeHidden(raw: Set<String>?): Set<ClipboardFilter> = raw.orEmpty()
        .mapNotNullTo(mutableSetOf()) { name -> ClipboardFilter.entries.firstOrNull { it.name == name && it != ClipboardFilter.ALL } }

    /** 只在收藏里出现的记录就是一组记录 key。 */
    fun decodeHomeHidden(raw: Set<String>?): Set<String> = raw.orEmpty().toSet()
}

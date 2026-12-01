package model

enum class SortType(val displayName: String) {
    TYPE_ASC("类型 (文件夹优先)"),
    TYPE_DESC("类型 (文件优先)"),
    NAME_ASC("名称 (A-Z)"),
    NAME_DESC("名称 (Z-A)"),
    DATE_ASC("日期 (最早)"),
    DATE_DESC("日期 (最新)"),
    SIZE_ASC("大小 (最小)"),
    SIZE_DESC("大小 (最大)");

    fun localizedName(strings: Strings): String = when (this) {
        TYPE_ASC -> strings.sortTypeFolderFirst
        TYPE_DESC -> strings.sortTypeFileFirst
        NAME_ASC -> strings.sortNameAZ
        NAME_DESC -> strings.sortNameZA
        DATE_ASC -> strings.sortDateOldest
        DATE_DESC -> strings.sortDateNewest
        SIZE_ASC -> strings.sortSizeSmallest
        SIZE_DESC -> strings.sortSizeLargest
    }

    companion object {
        fun updateDisplayNames() {
            // This can be called after StringsManager is initialized
        }
    }
}

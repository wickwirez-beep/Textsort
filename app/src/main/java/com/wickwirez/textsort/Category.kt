package com.wickwirez.textsort

enum class Category(val label: String, val color: Long) {
    PERSONAL("Personal", 0xFF5C6BC0),
    CODES("Verification codes", 0xFF42A5F5),
    BANKING("Banking & money", 0xFF66BB6A),
    BILLS("Bills & payments", 0xFFFFA726),
    ORDERS("Orders & deliveries", 0xFF8D6E63),
    TRAVEL("Travel & rides", 0xFF26C6DA),
    HEALTH("Health & appointments", 0xFFEF5350),
    ALERTS("Alerts & notices", 0xFFFFEE58),
    PROMOS("Promotions", 0xFFAB47BC),
    SCAM("Suspicious", 0xFFFF1744),
    OTHER("Other", 0xFF90A4AE);

    companion object {
        fun fromId(id: String?): Category = entries.firstOrNull { it.name == id } ?: OTHER
    }
}

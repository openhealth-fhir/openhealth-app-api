package us.myong.openhealth.api.ai.application.query

data class HistoryPage(val page: Int, val total: Long, val items: List<HistoryItem>)

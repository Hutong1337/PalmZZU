package com.palmzzu.app.data.repo

import com.palmzzu.app.data.eas.EasClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 考试 DTO → 实体：有效行过滤、同 id 去重、星期由日期反推、自然键兜底。 */
class ExamRepositoryMapTest {
    private fun dto(
        id: Long = 1L,
        name: String = "科目",
        date: String = "2027-01-04",
        start: Int = 1430,
        end: Int = 1630,
        place: String? = "主校区 北1 北1_109",
    ) = EasClient.ExamDto(
        id = id,
        courseCode = "C1",
        courseNameZh = name,
        examDate = date,
        startTime = start,
        endTime = end,
        place = place,
        examType = EasClient.NamedDto(nameZh = "期末"),
    )

    @Test
    fun `保留有效行并计算星期`() {
        val out = ExamRepository.mapExams(listOf(dto(id = 1001)), semesterId = 194, now = 123L)
        val e = out.single()
        assertEquals("exam:194:1001", e.id)
        assertEquals(1, e.weekday) // 2027-01-04 周一
        assertEquals("期末", e.examType)
        assertEquals(123L, e.updatedAt)
    }

    @Test
    fun `过滤无效行 日期或时间不合法 科目为空`() {
        val out = ExamRepository.mapExams(
            listOf(
                dto(id = 1, name = "正常"),
                dto(id = 2, name = "日期错", date = "2027/01/04"),
                dto(id = 3, name = "时间倒置", start = 1630, end = 1430),
                dto(id = 4, name = "  "),
                dto(id = 5, name = "非HHmm", start = 2460, end = 2500),
            ),
            semesterId = 194,
            now = 1L,
        )
        assertEquals(listOf("正常"), out.map { it.courseName })
    }

    @Test
    fun `同一 id 重复时保留后一条 不产生两条`() {
        val out = ExamRepository.mapExams(
            listOf(
                dto(id = 7, name = "旧名", place = "旧地点"),
                dto(id = 7, name = "新名", place = "新地点"),
            ),
            semesterId = 194,
            now = 1L,
        )
        assertEquals(1, out.size)
        assertEquals("新名", out.single().courseName)
        assertEquals("新地点", out.single().place)
    }

    @Test
    fun `无服务端 id 时用自然键摘要 稳定且不重复`() {
        val a = dto(id = 0L, name = "科目A")
        val b = dto(id = 0L, name = "科目A")
        val c = dto(id = 0L, name = "科目B")
        val out = ExamRepository.mapExams(listOf(a, b, c), semesterId = 194, now = 1L)
        assertEquals(2, out.size)
        assertTrue(out.all { it.id.startsWith("exam:194:n") })
    }
}

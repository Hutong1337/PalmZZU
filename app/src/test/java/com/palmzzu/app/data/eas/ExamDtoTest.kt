package com.palmzzu.app.data.eas

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 考试接口 DTO 解码：字段对齐 2026-12-20 真机实测返回；多余字段必须被忽略。 */
class ExamDtoTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    @Test
    fun `解码考试列表与嵌套类型`() {
        val raw = """
            [
              {
                "id": 10696032,
                "studentCode": "ignored",
                "courseCode": "371047",
                "courseNameZh": "大学英语（I）",
                "courseNameEn": "College English (I)",
                "examDate": "2027-01-04",
                "startTime": 1430,
                "endTime": 1630,
                "weekDay": 1,
                "place": "主校区 北1 北1_109",
                "placeEn": "Main Campus North1 109",
                "examType": {"id": 1, "code": "01", "nameZh": "期末", "nameEn": "Final", "enabled": true}
              }
            ]
        """.trimIndent()
        val list = json.decodeFromString<List<EasClient.ExamDto>>(raw)
        val d = list.single()
        assertEquals(10696032L, d.id)
        assertEquals("371047", d.courseCode)
        assertEquals("大学英语（I）", d.courseNameZh)
        assertEquals("2027-01-04", d.examDate)
        assertEquals(1430, d.startTime)
        assertEquals(1630, d.endTime)
        assertEquals("主校区 北1 北1_109", d.place)
        assertEquals("期末", d.examType?.nameZh)
    }

    @Test
    fun `缺失可选字段时使用默认值`() {
        val raw = """[{"courseNameZh":"科目","examDate":"2027-01-05","startTime":900,"endTime":1100}]"""
        val d = json.decodeFromString<List<EasClient.ExamDto>>(raw).single()
        assertEquals(0L, d.id)
        assertEquals("", d.courseCode)
        assertNull(d.place)
        assertNull(d.examType)
    }
}

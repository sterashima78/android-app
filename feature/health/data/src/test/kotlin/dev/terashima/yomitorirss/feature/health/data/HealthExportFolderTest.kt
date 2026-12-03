package dev.terashima.yomitorirss.feature.health.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HealthExportFolderTest {
  @Test
  fun repeatedExportReusesExistingDocument() {
    val documents = mutableListOf<String>()
    var creations = 0
    repeat(10) {
      val selected = resolveFixedExportDocument(documents.toList()) {
        creations++
        "document-1".also { documents.add(it) }
      }
      assertEquals("document-1", selected)
    }
    assertEquals(1, creations)
    assertEquals(1, documents.size)
  }

  @Test
  fun rememberedIdentitySurvivesDelayedFolderListing() {
    val selected = resolveFixedExportDocument(emptyList(), "document-1") {
      error("Must not create")
    }
    assertEquals("document-1", selected)
    assertThrows(IllegalStateException::class.java) {
      resolveFixedExportDocument(listOf("different-document"), "document-1") {
        error("Must not create")
      }
    }
  }

  @Test
  fun ambiguousNamesFailWithoutCreatingAnotherDocument() {
    var creations = 0
    assertThrows(IllegalStateException::class.java) {
      resolveFixedExportDocument(listOf("a", "b")) {
        creations++
        "c"
      }
    }
    assertEquals(0, creations)
  }
}

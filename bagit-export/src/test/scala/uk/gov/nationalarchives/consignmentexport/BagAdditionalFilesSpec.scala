package uk.gov.nationalarchives.consignmentexport

import cats.effect.unsafe.implicits.global
import graphql.codegen.GetConsignmentExport.getConsignmentForExport.GetConsignment.ConsignmentMetadata
import graphql.codegen.GetConsignmentExport.getConsignmentForExport.GetConsignment.Files.FileMetadata
import uk.gov.nationalarchives.consignmentexport.Validator.{ValidatedAntivirusMetadata, ValidatedFFIDMetadata}
import uk.gov.nationalarchives.tdr.common.utils.statuses.StatusValues.NoOriginalFileValue
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import scala.io.Source
import scala.jdk.CollectionConverters._
import scala.util.Using

class BagAdditionalFilesSpec extends ExportSpec {
  private def withBagAdditionalFiles[T](test: BagAdditionalFiles => T): T = {
    val tempDirectory = Files.createTempDirectory("bag-additional-files-spec")
    try {
      test(BagAdditionalFiles(tempDirectory))
    } finally {
      Using.resource(Files.walk(tempDirectory)) { paths =>
        paths.iterator().asScala.toSeq.reverse.foreach(Files.deleteIfExists)
      }
    }
  }

  private def csvLines(file: File): List[String] = Using.resource(Source.fromFile(file))(_.getLines().toList)

  "orderedExportProperties" should "return correctly ordered properties to be included in export for a Standard transfer" in {
    val expectedPropertiesOrder: List[String] = List(
      "file_reference","file_name","file_type","file_size","file_path","rights_copyright","legal_status","held_by",
      "date_last_modified","closure_type","closure_start_date","closure_period","foi_exemption_code","foi_exemption_asserted",
      "title_closed","title_alternate","description","description_closed","description_alternate","language","end_date",
      "file_name_translation","original_identifier","parent_reference","former_reference_department","UUID","restrictions_on_use",
      "related_material", "evidence_provided_by", "note", "copyright_details", "former_filepath_department", "catalogue_placement", "inventor", "citable_ref_prefix",
      "witness_reference_number", "holmes_urn")

    withBagAdditionalFiles { bagAdditionalFiles =>
      val orderedProperties = bagAdditionalFiles.orderedExportProperties(Standard)
      orderedProperties.size shouldBe expectedPropertiesOrder.size
      val propertiesOrder = orderedProperties.map(_.key)
      propertiesOrder should equal(expectedPropertiesOrder)
    }
  }

  "orderedExportProperties" should "return correctly ordered properties to be included in export for a Judgment transfer" in {
    val expectedPropertiesOrder: List[String] = List(
      "file_reference","file_name","file_type","file_size","file_path","rights_copyright","legal_status","held_by",
      "date_last_modified","closure_type","closure_start_date","closure_period","foi_exemption_code","foi_exemption_asserted",
      "title_closed","title_alternate","description","description_closed","description_alternate","language","end_date",
      "file_name_translation","original_identifier","parent_reference","former_reference_department","UUID","restrictions_on_use"
      ,"related_material","judgment_type", "judgment_update", "judgment_update_type", "judgment_update_details",
      "judgment_neutral_citation","judgment_no_neutral_citation", "judgment_reference", "evidence_provided_by", "note", "copyright_details",
      "former_filepath_department", "catalogue_placement", "inventor", "citable_ref_prefix", "witness_reference_number", "holmes_urn"
    )

    withBagAdditionalFiles { bagAdditionalFiles =>
      val orderedProperties = bagAdditionalFiles.orderedExportProperties(Judgment)
      orderedProperties.size shouldBe expectedPropertiesOrder.size
      val propertiesOrder = orderedProperties.map(_.key)
      propertiesOrder should equal(expectedPropertiesOrder)
    }
  }

  "exportValue" should "return empty value when no metadata present for property" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val value = bagAdditionalFiles.exportValue("key", None)
      value should equal("")
    }
  }

  "exportValue" should "return 'data' path value for designated property keys" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val value1 = bagAdditionalFiles.exportValue("file_path", Some("filePathValue"))
      value1 should equal("data/filePathValue")

      val value2 = bagAdditionalFiles.exportValue("original_identifier", Some("filePathValue"))
      value2 should equal("data/filePathValue")
    }
  }

  "exportValue" should "not prefix original_identifier when the original file is missing" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val value = bagAdditionalFiles.exportValue("original_identifier", Some(NoOriginalFileValue.value))
      value should equal(NoOriginalFileValue.value)
    }
  }

  "exportValue" should "return correctly formatted dates for 'date' type properties" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val dateTimeZeroSeconds = LocalDateTime.parse("2021-02-03T10:33:00.0").format(DateTimeFormatter.ISO_DATE_TIME)
      val value = bagAdditionalFiles.exportValue("date_last_modified", Some(dateTimeZeroSeconds))
      value should equal("2021-02-03T10:33:00")
    }
  }

  "exportValue" should "return the metadata value if property is not a special case" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val value = bagAdditionalFiles.exportValue("file_name", Some("value"))
      value should equal("value")
    }
  }

  "fileMetadataCsv" should "produce a file with the correct rows for a Standard consignment" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val lastModified = LocalDateTime.parse("2021-02-03T10:33:30.414")
      val originalFilePath = "originalFilePath"
      val fileMetadata = createMetadata(lastModified, originalFilePath) ++ List(
        FileMetadata("WitnessReferenceNumber", "witness123"),
        FileMetadata("HolmesURN", "holmes123")
      )

      val validatedFileMetadata = createFile(originalFilePath, fileMetadata, "File", "name", "ref1", Some("ref2"))
      val folderMetadata: List[FileMetadata] = List(
        FileMetadata("Filename", "folderName"),
        FileMetadata("ClientSideOriginalFilepath", "folder"),
        FileMetadata("FileType", "Folder"),
        FileMetadata("FileReference", "folderReference")
      )
      val validatedDirectoryMetadata = createFile(originalFilePath, folderMetadata, "Folder", "folderName", "ref1")
      val file = bagAdditionalFiles.createFileMetadataCsv(Standard, List(validatedFileMetadata, validatedDirectoryMetadata), List.empty).unsafeRunSync()
      val expectedOrderedHeaders = List(
        "file_reference", "file_name", "file_type", "file_size", "clientside_original_filepath", "rights_copyright", "legal_status",
        "held_by", "date_last_modified", "closure_type", "closure_start_date", "closure_period", "foi_exemption_code",
        "foi_exemption_asserted", "title_closed", "title_alternate", "description", "description_closed", "description_alternate",
        "language", "end_date", "file_name_translation", "original_filepath", "parent_reference", "former_reference_department", "UUID",
        "restrictions_on_use", "related_material", "evidence_provided_by", "note", "copyright_details", "former_filepath_department", "catalogue_placement", "inventor", "citable_ref_prefix",
        "witness_reference_number", "holmes_urn")
      val expectedOrderedFilePropertyValues = List(
        "fileReference", "fileName", "fileType", "1", "data/originalFilePath", "rightsCopyright", "legalStatus", "heldBy", "2021-02-03T10:33:30",
        "closureType", "2021-02-03T10:33:30", "30", "foiExemption;foiExemption2", "2021-02-03T10:33:30", "titleClosed", "titleAlternate",
        "description", "descriptionClosed", "descriptionAlternate", "language", "2021-02-03T10:33:30", "fileNameTranslation", "data/nonRedactedFilepath",
        "parentReference", "formerReferenceDepartment", "uuid", "restrictions on use", "relatedMaterial", "evidence provided by test", "my note", "my copyright details",
        "formerFilepathDepartment", "cataloguePlacement", "inventor", "citableRefPrefix", "witness123", "holmes123")

      val fileCsvLines = csvLines(file)
      val header = fileCsvLines.head
      val rest = fileCsvLines.tail
      header.split(",").toList should equal(expectedOrderedHeaders)
      rest.length should equal(2)
      rest.head.split(",").toList should equal(expectedOrderedFilePropertyValues)
      val folderRow = rest.last.split(",", -1).toList
      folderRow.take(5) should equal(List("folderReference", "folderName", "Folder", "", "data/folder"))
      folderRow.length shouldBe expectedOrderedHeaders.length
      folderRow.last shouldBe ""
    }
  }

  "fileMetadataCsv" should "produce a file with the correct rows for a Judgment consignment" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val lastModified = LocalDateTime.parse("2021-02-03T10:33:30.414")
      val originalFilePath = "originalFilePath"
      val fileMetadata = createMetadata(lastModified, originalFilePath) ++ List(
        FileMetadata("WitnessReferenceNumber", "witness123"),
        FileMetadata("HolmesURN", "holmes123")
      )

      val validatedFileMetadata = createFile(originalFilePath, fileMetadata, "File", "name", "ref1", Some("ref2"))
      val consignmentMetadata: List[ConsignmentMetadata] = List(
        ConsignmentMetadata("JudgmentType", "judgmentType"),
        ConsignmentMetadata("JudgmentUpdate", "judgmentUpdate"),
        ConsignmentMetadata("JudgmentUpdateType", "judgmentUpdateType"),
        ConsignmentMetadata("JudgmentUpdateDetails", "judgmentUpdateDetails"),
        ConsignmentMetadata("JudgmentNeutralCitation", "judgmentNeutralCitation"),
        ConsignmentMetadata("JudgmentNoNeutralCitation", "judgmentNoNeutralCitation"),
        ConsignmentMetadata("JudgmentReference", "judgmentReference"),
      )
      val file = bagAdditionalFiles.createFileMetadataCsv(Judgment, List(validatedFileMetadata), consignmentMetadata).unsafeRunSync()
      val expectedOrderedHeaders = List(
        "file_reference", "file_name", "file_type", "file_size", "clientside_original_filepath", "rights_copyright", "legal_status",
        "held_by", "date_last_modified", "closure_type", "closure_start_date", "closure_period", "foi_exemption_code",
        "foi_exemption_asserted", "title_closed", "title_alternate", "description", "description_closed", "description_alternate",
        "language", "end_date", "file_name_translation", "original_filepath", "parent_reference", "former_reference_department", "UUID",
        "restrictions_on_use", "related_material", "judgment_type", "judgment_update", "judgment_update_type", "judgment_update_details",
        "judgment_neutral_citation", "judgment_no_neutral_citation", "judgment_reference", "evidence_provided_by", "note", "copyright_details",
        "former_filepath_department", "catalogue_placement", "inventor", "citable_ref_prefix", "witness_reference_number", "holmes_urn"
      )
      val expectedOrderedFilePropertyValues = List(
        "fileReference", "fileName", "fileType", "1", "data/originalFilePath", "rightsCopyright", "legalStatus", "heldBy", "2021-02-03T10:33:30",
        "closureType", "2021-02-03T10:33:30", "30", "foiExemption;foiExemption2", "2021-02-03T10:33:30", "titleClosed", "titleAlternate",
        "description", "descriptionClosed", "descriptionAlternate", "language", "2021-02-03T10:33:30", "fileNameTranslation", "data/nonRedactedFilepath",
        "parentReference", "formerReferenceDepartment", "uuid", "restrictions on use", "relatedMaterial", "judgmentType", "judgmentUpdate", "judgmentUpdateType",
        "judgmentUpdateDetails", "judgmentNeutralCitation", "judgmentNoNeutralCitation", "judgmentReference", "evidence provided by test","my note", "my copyright details",
        "formerFilepathDepartment", "cataloguePlacement", "inventor", "citableRefPrefix", "witness123", "holmes123"
      )

      val fileCsvLines = csvLines(file)
      val header = fileCsvLines.head
      val rest = fileCsvLines.tail
      header.split(",").toList should equal(expectedOrderedHeaders)
      rest.length should equal(1)
      rest.head.split(",").toList should equal(expectedOrderedFilePropertyValues)
    }
  }

  "createFfidMetadataCsv" should "produce a file with the correct rows" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val metadata = ValidatedFFIDMetadata("path", "extension", "puid", "formatName", "false", "software", "softwareVersion", "binarySignatureFileVersion", "containerSignatureFileVersion")

      val file = bagAdditionalFiles.createFfidMetadataCsv(List(metadata)).unsafeRunSync()

      val fileCsvLines = csvLines(file)
      val header = fileCsvLines.head
      val rest = fileCsvLines.tail
      header should equal("Filepath,Extension,PUID,FormatName,ExtensionMismatch,FFID-Software,FFID-SoftwareVersion,FFID-BinarySignatureFileVersion,FFID-ContainerSignatureFileVersion")
      rest.length should equal(1)
      rest.head should equal("data/path,extension,puid,formatName,false,software,softwareVersion,binarySignatureFileVersion,containerSignatureFileVersion")
    }
  }

  "createAntivirusMetadataCsv" should "produce a file with the correct rows" in {
    withBagAdditionalFiles { bagAdditionalFiles =>
      val validatedAvMetadata = ValidatedAntivirusMetadata("filePath", "software", "softwareVersion")
      val file = bagAdditionalFiles.createAntivirusMetadataCsv(List(validatedAvMetadata)).unsafeRunSync()

      val fileCsvLines = csvLines(file)
      val header = fileCsvLines.head
      val rest = fileCsvLines.tail

      header should equal("Filepath,AV-Software,AV-SoftwareVersion")
      rest.length should equal(1)
      rest.head should equal("data/filePath,software,softwareVersion")
    }
  }
}

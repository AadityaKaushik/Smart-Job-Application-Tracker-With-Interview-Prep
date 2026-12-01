package com.cohort.api.service.application.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.exception.InvalidImportException;
import com.cohort.api.service.application.imports.ApplicationCsvParser.Candidate;
import com.cohort.api.service.application.imports.ApplicationCsvParser.Parsed;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Branch coverage for the CSV reader: delimiters, quoting, columns, source detection and value parsing. */
class ApplicationCsvParserBranchTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    private Parsed parse(String csv) {
        return ApplicationCsvParser.parse(csv.getBytes(StandardCharsets.UTF_8));
    }

    private Candidate interpret(Map<String, String> values) {
        return ApplicationCsvParser.interpret(new ApplicationCsvParser.RawRow(2, values), TODAY);
    }

    // --- reading the file -----------------------------------------------------------------------------------------

    @Test
    void anEmptyFileIsRejected() {
        assertThatThrownBy(() -> parse("")).isInstanceOf(InvalidImportException.class).hasMessageContaining("empty");
        assertThatThrownBy(() -> parse("\n\r\n  \n")).isInstanceOf(InvalidImportException.class).hasMessageContaining("empty");
    }

    @Test
    void aFileThatIsNotUtf8IsRejectedAndABomIsIgnored() {
        assertThatThrownBy(() -> ApplicationCsvParser.parse(new byte[] {(byte) 0xFF, (byte) 0xFE, 'a'}))
                .isInstanceOf(InvalidImportException.class).hasMessageContaining("UTF-8");
        assertThat(parse("﻿Company,Role\nAcme,Engineer").rows()).hasSize(1);
    }

    @Test
    void theHeaderNeedsACompanyAndARoleColumn() {
        assertThatThrownBy(() -> parse("Company,Notes\nAcme,hi")).isInstanceOf(InvalidImportException.class);
        assertThatThrownBy(() -> parse("Role,Notes\nEngineer,hi")).isInstanceOf(InvalidImportException.class);
    }

    @Test
    void tooManyRowsAreRejected() {
        StringBuilder csv = new StringBuilder("Company,Role\n");
        for (int i = 0; i < 1001; i++) {
            csv.append("Acme").append(i).append(",Engineer\n");
        }

        assertThatThrownBy(() -> parse(csv.toString())).isInstanceOf(InvalidImportException.class).hasMessageContaining("rows");
    }

    @Test
    void rowsMayHaveFewerOrMoreCellsAndRepeatedOrUnknownColumnsAreIgnored() {
        Parsed parsed = parse("Company,Role,Company,Mystery\nAcme,Engineer,Other,x,extra\nGlobex\n");

        assertThat(parsed.rows().get(0).values()).containsEntry("company", "Acme").containsEntry("role", "Engineer").doesNotContainValue("Other");
        assertThat(parsed.rows().get(1).values()).containsEntry("company", "Globex").doesNotContainKey("role");
    }

    // --- detecting the source -------------------------------------------------------------------------------------

    @Test
    void aLinkedinExportIsRecognisedByItsColumns() {
        assertThat(parse("Application Date,Company Name,Job Title\n2026-01-05,Acme,Engineer").source())
                .isEqualTo(ApplicationCsvParser.SOURCE_LINKEDIN);
    }

    @Test
    void aSpreadsheetTrackerHasAStatusColumnAndAtLeastOneExtra() {
        for (String extra : new String[] {"Salary", "Position", "Link", "Date Applied"}) {
            assertThat(parse("Company,Role,Status," + extra + "\nAcme,Engineer,applied,x").source())
                    .as(extra).isEqualTo(ApplicationCsvParser.SOURCE_TRACKER);
        }
        assertThat(parse("Company,Role,Status\nAcme,Engineer,applied").source()).isEqualTo(ApplicationCsvParser.SOURCE_STANDARD);
        assertThat(parse("Company,Role,Salary\nAcme,Engineer,10").source()).isEqualTo(ApplicationCsvParser.SOURCE_STANDARD);
        assertThat(parse("Company,Role\nAcme,Engineer").source()).isEqualTo(ApplicationCsvParser.SOURCE_STANDARD);
    }

    // --- tokenising -----------------------------------------------------------------------------------------------

    @Test
    void quotedCellsMayContainDelimitersNewlinesAndEscapedQuotes() {
        Parsed parsed = parse("Company,Role,Notes\n\"Acme, Inc\",Engineer,\"line one\nline \"\"two\"\"\"\n");

        assertThat(parsed.rows().get(0).values()).containsEntry("company", "Acme, Inc").containsEntry("notes", "line one\nline \"two\"");
    }

    @Test
    void aLoneClosingQuoteEndsTheQuotedSection() {
        assertThat(parse("Company,Role\n\"Acme\",Engineer").rows().get(0).values()).containsEntry("company", "Acme");
    }

    @Test
    void windowsOldMacAndUnixLineEndingsAllWork() {
        assertThat(parse("Company,Role\r\nAcme,Engineer\r\nGlobex,Analyst").rows()).hasSize(2);
        assertThat(parse("Company,Role\rAcme,Engineer\rGlobex,Analyst").rows()).hasSize(2);
        assertThat(parse("Company,Role\nAcme,Engineer\n\nGlobex,Analyst\n").rows()).hasSize(2);
    }

    @Test
    void semicolonsAndTabsAreDetectedAsDelimiters() {
        assertThat(parse("Company;Role\nAcme;Engineer").rows().get(0).values()).containsEntry("role", "Engineer");
        assertThat(parse("Company\tRole\nAcme\tEngineer").rows().get(0).values()).containsEntry("role", "Engineer");
        assertThat(parse("Company,Role,Location;Notes\nAcme,Engineer,Pune").rows().get(0).values()).containsEntry("role", "Engineer");
    }

    @Test
    void aFileMayEndMidQuoteOrOnACarriageReturn() {
        assertThat(parse("Company,Role\nAcme,\"Engineer\"").rows().get(0).values()).containsEntry("role", "Engineer");
        assertThat(parse("Company,Role\nAcme,Engineer\r").rows()).hasSize(1);
    }

    @Test
    void partialLinkedinHeadersAreNotMistakenForALinkedinExport() {
        assertThat(parse("Application Date,Company Name,Role\n2026-01-05,Acme,Engineer").source()).isEqualTo(ApplicationCsvParser.SOURCE_STANDARD);
        assertThat(parse("Company Name,Job Title\nAcme,Engineer").source()).isEqualTo(ApplicationCsvParser.SOURCE_STANDARD);
        assertThat(parse("Application Date,Company,Job Title\n2026-01-05,Acme,Engineer").source()).isEqualTo(ApplicationCsvParser.SOURCE_STANDARD);
    }

    @Test
    void aFileWithOnlyAHeaderHasNoRows() {
        assertThat(parse("Company,Role").rows()).isEmpty();
    }

    // --- interpreting a row ---------------------------------------------------------------------------------------

    @Test
    void aRowNeedsACompanyAndARoleOfSensibleLength() {
        assertThat(interpret(Map.of("role", "Engineer")).error()).contains("required");
        assertThat(interpret(Map.of("company", "Acme")).error()).contains("required");
        assertThat(interpret(Map.of("company", "x".repeat(201), "role", "Engineer")).error()).contains("too long");
        assertThat(interpret(Map.of("company", "Acme", "role", "y".repeat(301))).error()).contains("too long");
        assertThat(interpret(Map.of("company", "Acme", "role", "Engineer")).valid()).isTrue();
    }

    @Test
    void salaryIsFoldedIntoTheNotes() {
        assertThat(interpret(Map.of("company", "Acme", "role", "Engineer", "salary", "10 LPA")).notes()).isEqualTo("Salary: 10 LPA");
        assertThat(interpret(Map.of("company", "Acme", "role", "Engineer", "salary", "10 LPA", "notes", "Referred")).notes())
                .isEqualTo("Referred\nSalary: 10 LPA");
        assertThat(interpret(Map.of("company", "Acme", "role", "Engineer", "salary", "  ")).notes()).isNull();
    }

    @Test
    void statusesFallBackByWarningOrBySource() {
        Candidate blank = ApplicationCsvParser.interpret(new ApplicationCsvParser.RawRow(2, Map.of("company", "A", "role", "B")), TODAY,
                ApplicationCsvParser.SOURCE_LINKEDIN);
        assertThat(blank.status()).isEqualTo(ApplicationStatus.APPLIED);
        assertThat(interpret(Map.of("company", "A", "role", "B")).status()).isEqualTo(ApplicationStatus.SAVED);
        assertThat(interpret(Map.of("company", "A", "role", "B", "status", "final round")).status()).isEqualTo(ApplicationStatus.FINAL_ROUND);
        Candidate unknown = interpret(Map.of("company", "A", "role", "B", "status", "somewhere"));
        assertThat(unknown.status()).isEqualTo(ApplicationStatus.SAVED);
        assertThat(unknown.warnings()).anyMatch(warning -> warning.contains("Unknown status"));
    }

    @Test
    void datesAreReadInSeveralFormatsAndBadOnesFallBackToToday() {
        assertThat(interpret(Map.of("company", "A", "role", "B", "appliedDate", "2026-02-03")).dateApplied()).isEqualTo(LocalDate.of(2026, 2, 3));
        assertThat(interpret(Map.of("company", "A", "role", "B", "appliedDate", "2026-2-3")).dateApplied()).isEqualTo(LocalDate.of(2026, 2, 3));
        assertThat(interpret(Map.of("company", "A", "role", "B", "appliedDate", "3/2/2026")).dateApplied()).isEqualTo(LocalDate.of(2026, 2, 3));
        assertThat(interpret(Map.of("company", "A", "role", "B", "appliedDate", "3-2-2026")).dateApplied()).isEqualTo(LocalDate.of(2026, 2, 3));
        assertThat(interpret(Map.of("company", "A", "role", "B", "appliedDate", "2026-02-03T10:15:00Z")).dateApplied())
                .isEqualTo(LocalDate.of(2026, 2, 3));
        Candidate usStyle = ApplicationCsvParser.interpret(new ApplicationCsvParser.RawRow(2, Map.of("company", "A", "role", "B", "appliedDate", "2/3/2026")),
                TODAY, ApplicationCsvParser.SOURCE_LINKEDIN);
        assertThat(usStyle.dateApplied()).isEqualTo(LocalDate.of(2026, 2, 3));

        Candidate missing = interpret(Map.of("company", "A", "role", "B"));
        assertThat(missing.dateApplied()).isEqualTo(TODAY);
        assertThat(missing.warnings()).anyMatch(warning -> warning.contains("No applied date"));
        Candidate future = interpret(Map.of("company", "A", "role", "B", "appliedDate", "2030-01-01"));
        assertThat(future.dateApplied()).isEqualTo(TODAY);
        assertThat(future.warnings()).anyMatch(warning -> warning.contains("future"));
        Candidate garbage = interpret(Map.of("company", "A", "role", "B", "appliedDate", "last tuesday"));
        assertThat(garbage.dateApplied()).isEqualTo(TODAY);
        assertThat(garbage.warnings()).anyMatch(warning -> warning.contains("Could not read"));
    }
}

package com.cohort.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import com.cohort.api.validation.TextQuality.Hint;
import com.cohort.api.validation.TextQuality.Problem;
import jakarta.validation.ConstraintValidatorContext;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Branch coverage for the input validators and the text-quality checks behind them. */
class ValidatorsBranchTest {
    private final ConstraintValidatorContext context = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);

    // --- links ----------------------------------------------------------------------------------------------------

    @Test
    void aLinkMustBeAnAbsoluteHttpOrHttpsAddressWithAHost() {
        HttpUrl.Validator validator = new HttpUrl.Validator();

        assertThat(validator.isValid(null, context)).isTrue();
        assertThat(validator.isValid("   ", context)).isTrue();
        assertThat(validator.isValid("https://example.com/jobs/1", context)).isTrue();
        assertThat(validator.isValid("  HTTP://Example.com  ", context)).isTrue();
        assertThat(validator.isValid("example.com/jobs", context)).isFalse(); // no scheme
        assertThat(validator.isValid("ftp://example.com", context)).isFalse();
        assertThat(validator.isValid("http:/nohost", context)).isFalse();
        assertThat(validator.isValid("http://exa mple.com", context)).isFalse(); // not a valid URI
        assertThat(validator.isValid("https://example.com/" + "a".repeat(2100), context)).isFalse(); // too long
    }

    // --- names ----------------------------------------------------------------------------------------------------

    @Test
    void aCleanNameHasLettersAndDoesNotRepeatOneCharacter() {
        CleanNameValidator validator = new CleanNameValidator();

        assertThat(validator.isValid(null, context)).isTrue();
        assertThat(validator.isValid("", context)).isTrue();
        assertThat(validator.isValid("Acme Corp", context)).isTrue();
        assertThat(validator.isValid("----", context)).isFalse(); // no letter or number
        assertThat(validator.isValid("Aaaaaaaaaa Inc", context)).isFalse(); // one character repeated
    }

    @Test
    void meaningfulTextIsCheckedOnlyWhenPresent() {
        MeaningfulTextValidator validator = new MeaningfulTextValidator();

        assertThat(validator.isValid(null, context)).isTrue();
        assertThat(validator.isValid("", context)).isTrue();
        assertThat(validator.isValid("The panel asked about graphs and caching.", context)).isTrue();
        assertThat(validator.isValid("aaaaaaaaaaaaaaaa", context)).isFalse();
    }

    // --- dates ----------------------------------------------------------------------------------------------------

    @Test
    void aPlausibleInstantIsNotBefore2000AndNotFarAhead() {
        PlausibleDate.OnInstant validator = new PlausibleDate.OnInstant();

        assertThat(validator.isValid(null, context)).isTrue();
        assertThat(validator.isValid(Instant.now(), context)).isTrue();
        assertThat(validator.isValid(LocalDate.of(1999, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC), context)).isFalse();
        assertThat(validator.isValid(Instant.now().plusSeconds(3L * 365 * 86400), context)).isFalse();
    }

    // --- salary ---------------------------------------------------------------------------------------------------

    private record Salary(BigDecimal salaryMin, BigDecimal salaryMax, String salaryCurrency) implements SalaryRange {
    }

    private ValidSalary.Validator salaryValidator(boolean currencyRequired) {
        ValidSalary.Validator validator = new ValidSalary.Validator();
        ValidSalary annotation = mock(ValidSalary.class);
        org.mockito.Mockito.when(annotation.currencyRequired()).thenReturn(currencyRequired);
        validator.initialize(annotation);
        return validator;
    }

    @Test
    void aSalaryRangeIsCheckedForOrderAmountsAndCurrency() {
        ValidSalary.Validator lenient = salaryValidator(false);
        ValidSalary.Validator strict = salaryValidator(true);

        assertThat(lenient.isValid(null, context)).isTrue();
        assertThat(lenient.isValid(new Salary(null, null, null), context)).isTrue();
        assertThat(lenient.isValid(new Salary(new BigDecimal("10"), new BigDecimal("20"), "inr"), context)).isTrue();
        assertThat(lenient.isValid(new Salary(new BigDecimal("30"), new BigDecimal("20"), "INR"), context)).isFalse(); // min > max
        assertThat(lenient.isValid(new Salary(new BigDecimal("10"), null, "ZZZZ"), context)).isFalse(); // unknown currency
        assertThat(lenient.isValid(new Salary(new BigDecimal("10"), null, "not-a-currency"), context)).isFalse();
        assertThat(lenient.isValid(new Salary(new BigDecimal("-1"), null, "INR"), context)).isFalse();
        assertThat(lenient.isValid(new Salary(null, new BigDecimal("100000001"), "INR"), context)).isFalse();
        assertThat(lenient.isValid(new Salary(new BigDecimal("10"), null, null), context)).isTrue(); // currency optional here
        assertThat(lenient.isValid(new Salary(new BigDecimal("10"), null, ""), context)).isTrue();
        assertThat(strict.isValid(new Salary(new BigDecimal("10"), null, null), context)).isFalse(); // currency required
        assertThat(strict.isValid(new Salary(new BigDecimal("10"), null, ""), context)).isFalse();
        assertThat(strict.isValid(new Salary(null, null, null), context)).isTrue(); // no amount, so no currency needed
    }

    // --- text quality ---------------------------------------------------------------------------------------------

    @Test
    void textQualityNamesTheProblemWithAnEntry() {
        assertThat(TextQuality.problem(null)).contains(Problem.EMPTY);
        assertThat(TextQuality.problem("   ")).contains(Problem.EMPTY);
        assertThat(TextQuality.problem("bad\u0007bell")).contains(Problem.CONTROL_CHARACTERS);
        assertThat(TextQuality.problem("line one\nline two\r\nand\ttabs are fine")).isEmpty(); // ordinary whitespace controls
        assertThat(TextQuality.problem("12345 67890")).contains(Problem.NO_LETTERS);
        assertThat(TextQuality.problem("a1234567890123456")).contains(Problem.TOO_FEW_LETTERS);
        assertThat(TextQuality.problem("zzzzzzzzzzzz fine words here")).contains(Problem.REPEATED_CHARACTER);
        assertThat(TextQuality.problem("ok ok ok ok ok")).contains(Problem.REPEATED_WORD);
        assertThat(TextQuality.problem("asdfghjkl qwertyuiop")).contains(Problem.KEYBOARD_MASH);
        assertThat(TextQuality.problem("The panel asked about graphs and caching.")).isEmpty();
    }

    @Test
    void aNonBreakingSpaceCountsAsSpaceAndLeadingSeparatorsAreIgnored() {
        assertThat(TextQuality.problem("  hello world")).isEmpty();
        assertThat(TextQuality.problem("!!! The round was about graphs")).isEmpty();
    }

    @Test
    void aMashCheckOnNoTokensIsFalse() throws Exception {
        Method isMash = TextQuality.class.getDeclaredMethod("isMash", List.class);
        isMash.setAccessible(true);

        assertThat((boolean) isMash.invoke(null, List.of())).isFalse();
        assertThat((boolean) isMash.invoke(null, List.of("hello", "world"))).isFalse();
        assertThat((boolean) isMash.invoke(null, List.of("asdfgh"))).isTrue();
    }

    @Test
    void hintsPointOutContactDetailsFillerAndOffTopicText() {
        assertThat(TextQuality.hints(null, true)).isEmpty();
        assertThat(TextQuality.hints("  ", true)).isEmpty();
        assertThat(TextQuality.hints("email me at someone@example.com about the interview", false)).contains(Hint.CONTAINS_CONTACT_DETAILS);
        assertThat(TextQuality.hints("call +91 98765 43210 about the interview", false)).contains(Hint.CONTAINS_CONTACT_DETAILS);
        assertThat(TextQuality.hints("it was the", false)).contains(Hint.STOPWORDS_ONLY);
        assertThat(TextQuality.hints("my cat likes sleeping on warm windows", true)).contains(Hint.OFF_TOPIC);
        assertThat(TextQuality.hints("my cat likes sleeping on warm windows", false)).isEmpty();
        assertThat(TextQuality.hints("my java cat likes sleeping on windows", true)).isEmpty(); // an exact topic word
        assertThat(TextQuality.hints("my cat likes the interview windows", true)).isEmpty(); // a topic prefix
        assertThat(TextQuality.hints("मुझे यह कंपनी बहुत पसंद आई आज", true)).isEmpty(); // not Latin script
        assertThat(TextQuality.hints("short text only", true)).isEmpty(); // too few words
    }
}

package com.controlecredito.domain.usecase

import com.controlecredito.domain.finance.InterestTerms
import com.controlecredito.domain.finance.LoanValidator
import com.controlecredito.domain.model.InterestType
import com.controlecredito.domain.model.NewLoan
import com.controlecredito.domain.model.Person
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LoanValidatorTest {
    private val terms = InterestTerms(InterestType.FIXED, fixedCents = 10_000)
    private fun loan(p: Long = 100_000, t: InterestTerms = terms, due: LocalDate = LocalDate.of(2026, 12, 1)) =
        NewLoan(1, p, t, LocalDate.of(2026, 11, 1), due)

    @Test fun `empréstimo valido`() = assertNull(LoanValidator.validate(loan()))
    @Test fun `principal zero`() = assertTrue(LoanValidator.validate(loan(p = 0)) != null)
    @Test fun `juros zero fixos sao permitidos`() =
        assertNull(LoanValidator.validate(loan(t = InterestTerms(InterestType.FIXED, fixedCents = 0))))
    @Test fun `taxa zero e percentual que arredonda para zero sao permitidos`() {
        assertNull(LoanValidator.validate(loan(t = InterestTerms(InterestType.PERCENTAGE, rateBps = 0))))
        assertNull(LoanValidator.validate(loan(p = 10, t = InterestTerms(InterestType.PERCENTAGE, rateBps = 1))))
    }
    @Test fun `vencimento anterior ao inicio`() =
        assertTrue(LoanValidator.validate(loan(due = LocalDate.of(2026, 10, 1))) != null)
    @Test fun `limites e overflow sao rejeitados com mensagem`() {
        assertTrue(LoanValidator.validate(loan(p = LoanValidator.MAX_CENTS + 1)) != null)
        assertTrue(LoanValidator.validate(loan(t = InterestTerms(InterestType.FIXED, fixedCents = Long.MAX_VALUE))) != null)
        // principal no limite com taxa enorme: resultado nao cabe em Long
        val huge = InterestTerms(InterestType.PERCENTAGE, rateBps = Int.MAX_VALUE)
        LoanValidator.validate(loan(p = 1_000, t = huge)) // nao propaga excecao (valida ou rejeita com mensagem)
    }

    @Test fun `cliente inativo e impedido de receber novos emprestimos`() {
        assertEquals(LoanValidator.INACTIVE_PERSON_MESSAGE, LoanValidator.validate(loan(), isPersonActive = false))
        val inativo = Person(id = 1, name = "Ana", isActive = false)
        assertEquals(LoanValidator.INACTIVE_PERSON_MESSAGE, LoanValidator.validate(loan(), inativo))
    }

    @Test fun `cliente ativo passa na validacao e cliente inexistente falha`() {
        assertNull(LoanValidator.validate(loan(), Person(id = 1, name = "Ana", isActive = true)))
        assertTrue(LoanValidator.validate(loan(), person = null) != null)
    }
}

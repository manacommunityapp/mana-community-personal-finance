package com.manacommunity.personalfinance.service;

import com.manacommunity.personalfinance.dto.*;
import com.manacommunity.personalfinance.entity.*;
import com.manacommunity.personalfinance.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonalFinanceServiceTest {

    @Mock
    private FinanceAccountRepository accountRepo;
    @Mock
    private FinanceTransactionRepository txnRepo;
    @Mock
    private FinanceCategoryRepository categoryRepo;
    @Mock
    private FinanceBudgetRepository budgetRepo;
    @Mock
    private FinanceBillRepository billRepo;
    @Mock
    private FinanceRecurringTxnRepository recurringRepo;

    @InjectMocks
    private PersonalFinanceService service;

    private Long userId = 101L;
    private FinanceAccount checkingAccount;
    private FinanceAccount savingsAccount;
    private FinanceCategory groceriesCategory;

    @BeforeEach
    void setUp() {
        checkingAccount = FinanceAccount.builder()
                .id(1L)
                .userId(userId)
                .accountName("HDFC Checking")
                .accountType(FinanceAccount.AccountType.BANK)
                .balance(new BigDecimal("50000.00"))
                .currency("INR")
                .active(true)
                .build();

        savingsAccount = FinanceAccount.builder()
                .id(2L)
                .userId(userId)
                .accountName("ICICI Savings")
                .accountType(FinanceAccount.AccountType.BANK)
                .balance(new BigDecimal("100000.00"))
                .currency("INR")
                .active(true)
                .build();

        groceriesCategory = FinanceCategory.builder()
                .id(10L)
                .name("Groceries")
                .categoryType(FinanceCategory.CategoryType.EXPENSE)
                .userId(userId)
                .build();
    }

    @Test
    @DisplayName("Test 1: Create Expense Transaction reduces Account Balance")
    void testCreateExpenseTransaction_ReducesBalance() {
        when(accountRepo.findById(1L)).thenReturn(Optional.of(checkingAccount));
        when(categoryRepo.findById(10L)).thenReturn(Optional.of(groceriesCategory));
        when(txnRepo.save(any(FinanceTransaction.class))).thenAnswer(i -> {
            FinanceTransaction t = i.getArgument(0);
            t.setId(500L);
            return t;
        });

        TransactionRequest req = new TransactionRequest(
                1L,
                "EXPENSE",
                new BigDecimal("2500.00"),
                10L,
                LocalDate.now(),
                "Supermarket grocery run",
                "Nature's Basket",
                null,
                "Weekly organic groceries"
        );

        TransactionResponse res = service.createTransaction(userId, req);

        assertNotNull(res);
        assertEquals(new BigDecimal("2500.00"), res.amount());
        assertEquals("EXPENSE", res.txnType());
        // Balance reduced from 50,000 to 47,500
        assertEquals(new BigDecimal("47500.00"), checkingAccount.getBalance());
        verify(accountRepo, times(1)).save(checkingAccount);
    }

    @Test
    @DisplayName("Test 2: Inter-Account Transfer updates both Source and Destination Balances atomically")
    void testTransferBetweenAccounts_UpdatesBothBalances() {
        when(accountRepo.findById(1L)).thenReturn(Optional.of(checkingAccount));
        when(accountRepo.findById(2L)).thenReturn(Optional.of(savingsAccount));
        when(txnRepo.save(any(FinanceTransaction.class))).thenAnswer(i -> {
            FinanceTransaction t = i.getArgument(0);
            t.setId(501L);
            return t;
        });

        TransactionRequest req = new TransactionRequest(
                1L,
                "TRANSFER",
                new BigDecimal("15000.00"),
                null,
                LocalDate.now(),
                "Monthly savings sweep",
                null,
                2L,
                "Transfer to savings"
        );

        TransactionResponse res = service.createTransaction(userId, req);

        assertNotNull(res);
        assertEquals("TRANSFER", res.txnType());
        // Checking reduced from 50k to 35k
        assertEquals(new BigDecimal("35000.00"), checkingAccount.getBalance());
        // Savings increased from 100k to 115k
        assertEquals(new BigDecimal("115000.00"), savingsAccount.getBalance());
        verify(accountRepo, times(1)).save(checkingAccount);
        verify(accountRepo, times(1)).save(savingsAccount);
    }

    @Test
    @DisplayName("Test 3: Category Budget creation & threshold tracking")
    void testCreateBudget_CalculatesSpentAndThreshold() {
        when(categoryRepo.findById(10L)).thenReturn(Optional.of(groceriesCategory));
        when(budgetRepo.findByUserIdAndCategoryIdAndBudgetYearAndBudgetMonth(userId, 10L, 2026, 10))
                .thenReturn(Optional.empty());
        when(budgetRepo.save(any(FinanceBudget.class))).thenAnswer(i -> {
            FinanceBudget b = i.getArgument(0);
            b.setId(200L);
            return b;
        });
        when(txnRepo.sumExpensesByCategoryAndDateRange(eq(userId), eq(10L), any(), any()))
                .thenReturn(new BigDecimal("8200.00"));

        BudgetRequest req = new BudgetRequest(
                10L,
                new BigDecimal("10000.00"),
                "MONTHLY",
                2026,
                10,
                80
        );

        BudgetResponse res = service.createBudget(userId, req);

        assertNotNull(res);
        assertEquals(new BigDecimal("10000.00"), res.budgetAmount());
        assertEquals(new BigDecimal("8200.00"), res.spentAmount());
        assertEquals(80, res.alertThresholdPct());
        verify(budgetRepo, times(1)).save(any(FinanceBudget.class));
    }

    @Test
    @DisplayName("Test 4: Due Recurring Subscription Processing generates Transactions and advances Due Date")
    void testProcessDueRecurringTransactions_GeneratesTxnAndAdvancesDueDate() {
        FinanceRecurringTxn recurring = FinanceRecurringTxn.builder()
                .id(300L)
                .userId(userId)
                .account(checkingAccount)
                .txnType(FinanceTransaction.TxnType.EXPENSE)
                .amount(new BigDecimal("649.00"))
                .category(groceriesCategory)
                .description("Netflix Premium 4K")
                .frequency(FinanceBill.RecurrencePeriod.MONTHLY)
                .startDate(LocalDate.of(2026, 9, 1))
                .nextDueDate(LocalDate.of(2026, 10, 1))
                .active(true)
                .build();

        when(recurringRepo.findByActiveTrueAndNextDueDateLessThanEqual(any(LocalDate.class)))
                .thenReturn(List.of(recurring));
        when(txnRepo.save(any(FinanceTransaction.class))).thenAnswer(i -> {
            FinanceTransaction t = i.getArgument(0);
            t.setId(600L);
            return t;
        });

        List<TransactionResponse> results = service.processDueRecurringTransactions(LocalDate.of(2026, 10, 5));

        assertNotNull(results);
        assertEquals(1, results.size());
        assertEquals(new BigDecimal("649.00"), results.get(0).amount());
        assertTrue(results.get(0).recurringInstance());

        // Checking account balance deducted: 50,000 - 649 = 49,351
        assertEquals(new BigDecimal("49351.00"), checkingAccount.getBalance());

        // Next due date advanced to 2026-11-01
        assertEquals(LocalDate.of(2026, 11, 1), recurring.getNextDueDate());
        verify(recurringRepo, times(1)).save(recurring);
    }

    @Test
    @DisplayName("Test 5: Monthly Summary Aggregates Total Balance, Income, Expenses, and Savings")
    void testGetSummary_AggregatesFinancialHealth() {
        when(accountRepo.sumBalanceByUserId(userId)).thenReturn(new BigDecimal("150000.00"));
        when(txnRepo.sumByUserAndTypeAndDateRange(eq(userId), eq(FinanceTransaction.TxnType.INCOME), any(), any()))
                .thenReturn(new BigDecimal("120000.00"));
        when(txnRepo.sumByUserAndTypeAndDateRange(eq(userId), eq(FinanceTransaction.TxnType.EXPENSE), any(), any()))
                .thenReturn(new BigDecimal("45000.00"));
        when(accountRepo.countByUserIdAndActiveTrue(userId)).thenReturn(2);
        when(billRepo.countByUserIdAndStatus(userId, FinanceBill.BillStatus.PENDING)).thenReturn(1);
        when(billRepo.sumPendingAmount(userId)).thenReturn(new BigDecimal("3500.00"));
        when(txnRepo.sumExpensesByCategory(eq(userId), any(), any())).thenReturn(List.of());

        FinanceSummaryResponse summary = service.getSummary(userId);

        assertNotNull(summary);
        assertEquals(new BigDecimal("150000.00"), summary.totalBalance());
        assertEquals(new BigDecimal("120000.00"), summary.monthIncome());
        assertEquals(new BigDecimal("45000.00"), summary.monthExpenses());
        assertEquals(new BigDecimal("75000.00"), summary.monthSavings());
        assertEquals(2, summary.totalAccounts());
        assertEquals(1, summary.pendingBills());
        assertEquals(new BigDecimal("3500.00"), summary.pendingBillsAmount());
    }
}

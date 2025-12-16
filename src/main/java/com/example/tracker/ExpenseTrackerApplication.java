package com.example.tracker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@SpringBootApplication
@RestController
@RequestMapping("/api")
@CrossOrigin
public class ExpenseTrackerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExpenseTrackerApplication.class, args);
    }

    // ====== MODELS ======

    enum BudgetType { NEED, WANT, SAVINGS }

    public static class BudgetConfig {
        public double monthlyIncome;
        public double startingBalance;
        public double needsTarget;
        public double wantsTarget;
        public double savingsTarget;
    }

    public static class Expense {
        public LocalDate date;
        public String description;
        public String categoryTag;
        public double amount;
        public BudgetType budgetType;
    }

    public static class CategorySummary {
        public String tag;
        public double total;

        public CategorySummary(String tag, double total) {
            this.tag = tag;
            this.total = total;
        }
    }

    public static class SummaryResponse {
        public BudgetConfig config;
        public double totalNeeds;
        public double totalWants;
        public double totalSavingsContrib;
        public double totalSpent;
        public double currentFunds;
        public double depreciatedSavings;
        public double remainingSavingsGoal;
        public List<CategorySummary> categories;
    }

    // ====== STORAGE ======

    private BudgetConfig budgetConfig = new BudgetConfig();
    private final List<Expense> expenses = new ArrayList<>();

    // ====== SAFE AUTO-CATEGORIZATION ======

    private BudgetType autoCategorize(String description, BudgetType userChoice) {

        // User override always wins
        if (userChoice != null) {
            return userChoice;
        }

        if (description == null || description.isBlank()) {
            return BudgetType.WANT;
        }

        String desc = description.toLowerCase();

        // Strong NEED indicators only
        List<String> needKeywords = List.of(
                "rent", "electricity", "water bill", "wifi",
                "internet", "medicine", "doctor", "hospital",
                "grocery", "groceries", "milk", "insurance"
        );

        // Strong SAVINGS indicators
        List<String> savingsKeywords = List.of(
                "sip", "fd", "rd", "investment", "mutual fund", "savings"
        );

        for (String k : needKeywords) {
            if (desc.contains(k)) return BudgetType.NEED;
        }

        for (String k : savingsKeywords) {
            if (desc.contains(k)) return BudgetType.SAVINGS;
        }

        // Safe fallback
        return BudgetType.WANT;
    }

    // ====== API ======

    @PostMapping("/config")
    public BudgetConfig setConfig(@RequestBody BudgetConfig input) {
        budgetConfig.monthlyIncome = input.monthlyIncome;
        budgetConfig.startingBalance = input.startingBalance;

        budgetConfig.needsTarget = budgetConfig.monthlyIncome * 0.50;
        budgetConfig.wantsTarget = budgetConfig.monthlyIncome * 0.30;
        budgetConfig.savingsTarget = budgetConfig.monthlyIncome * 0.20;

        return budgetConfig;
    }

    @GetMapping("/config")
    public BudgetConfig getConfig() {
        return budgetConfig;
    }

    @PostMapping("/expenses")
    public Expense addExpense(@RequestBody Expense req) {

        if (req.date == null) {
            req.date = LocalDate.now();
        }

        req.budgetType = autoCategorize(req.description, req.budgetType);
        expenses.add(req);
        return req;
    }

    @GetMapping("/expenses")
    public List<Expense> getExpenses() {
        return expenses;
    }

    @GetMapping("/summary")
    public SummaryResponse getSummary() {

        SummaryResponse s = new SummaryResponse();
        s.config = budgetConfig;

        s.totalNeeds = expenses.stream()
                .filter(e -> e.budgetType == BudgetType.NEED)
                .mapToDouble(e -> e.amount)
                .sum();

        s.totalWants = expenses.stream()
                .filter(e -> e.budgetType == BudgetType.WANT)
                .mapToDouble(e -> e.amount)
                .sum();

        s.totalSavingsContrib = expenses.stream()
                .filter(e -> e.budgetType == BudgetType.SAVINGS)
                .mapToDouble(e -> e.amount)
                .sum();

        s.totalSpent = s.totalNeeds + s.totalWants + s.totalSavingsContrib;

        s.currentFunds = budgetConfig.startingBalance +
                budgetConfig.monthlyIncome - s.totalSpent;

        double extraNeeds = Math.max(0, s.totalNeeds - budgetConfig.needsTarget);
        double extraWants = Math.max(0, s.totalWants - budgetConfig.wantsTarget);

        s.depreciatedSavings = extraNeeds + extraWants;

        s.remainingSavingsGoal =
                Math.max(0, budgetConfig.savingsTarget - s.depreciatedSavings);

        Map<String, Double> catMap = expenses.stream()
                .collect(Collectors.groupingBy(
                        e -> e.categoryTag != null ? e.categoryTag : "Other",
                        Collectors.summingDouble(e -> e.amount)));

        s.categories = catMap.entrySet().stream()
                .map(e -> new CategorySummary(e.getKey(), e.getValue()))
                .collect(Collectors.toList());

        return s;
    }

    @DeleteMapping("/reset")
    public void reset() {
        expenses.clear();
        budgetConfig = new BudgetConfig();
    }
}

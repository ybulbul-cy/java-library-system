package com.labnotebook.library.cli;

import com.labnotebook.library.application.BackupService;
import com.labnotebook.library.application.CatalogService;
import com.labnotebook.library.application.CodeGenerator;
import com.labnotebook.library.application.DemoSeeder;
import com.labnotebook.library.application.LoanService;
import com.labnotebook.library.application.MemberService;
import com.labnotebook.library.application.ReportExporter;
import com.labnotebook.library.application.ReportService;
import com.labnotebook.library.application.SecureCodeGenerator;
import com.labnotebook.library.config.AppConfig;
import com.labnotebook.library.infrastructure.csv.CsvExporter;
import com.labnotebook.library.infrastructure.sqlite.SqliteAuditRepository;
import com.labnotebook.library.infrastructure.sqlite.SqliteBookRepository;
import com.labnotebook.library.infrastructure.sqlite.SqliteCopyRepository;
import com.labnotebook.library.infrastructure.sqlite.SqliteDatabase;
import com.labnotebook.library.infrastructure.sqlite.SqliteLoanRepository;
import com.labnotebook.library.infrastructure.sqlite.SqliteMaintenance;
import com.labnotebook.library.infrastructure.sqlite.SqliteMemberRepository;
import com.labnotebook.library.infrastructure.sqlite.SqliteReportRepository;
import com.labnotebook.library.infrastructure.sqlite.SqliteTransactionManager;
import com.labnotebook.library.repository.AuditRepository;
import com.labnotebook.library.repository.BookRepository;
import com.labnotebook.library.repository.CopyRepository;
import com.labnotebook.library.repository.LoanRepository;
import com.labnotebook.library.repository.MemberRepository;
import com.labnotebook.library.repository.TransactionManager;

/** Composition root: wires SQLite repositories into the application services. */
public final class AppContext {
    public final AppConfig config;
    public final SqliteDatabase database;
    public final TransactionManager tm;
    public final BookRepository books;
    public final CopyRepository copies;
    public final MemberRepository members;
    public final LoanRepository loans;
    public final AuditRepository audit;
    public final CatalogService catalog;
    public final MemberService memberService;
    public final LoanService loanService;
    public final ReportService reports;
    public final BackupService backups;
    public final ReportExporter exporter;
    public final CodeGenerator codes;
    public final DemoSeeder seeder;

    private AppContext(AppConfig config, LoanRepository loanRepository) {
        this.config = config;
        this.database = SqliteDatabase.openAndMigrate(config.databaseFile());
        this.tm = new SqliteTransactionManager(database);
        this.books = new SqliteBookRepository();
        this.copies = new SqliteCopyRepository();
        this.members = new SqliteMemberRepository();
        this.loans = loanRepository == null ? new SqliteLoanRepository() : loanRepository;
        this.audit = new SqliteAuditRepository();
        this.catalog = new CatalogService(tm, books, copies, loans, audit, config.clock());
        this.memberService = new MemberService(tm, members, audit, config.clock());
        this.loanService = new LoanService(tm, members, copies, books, loans, audit, config.clock());
        this.reports = new ReportService(tm, new SqliteReportRepository(), members, copies, config.clock());
        this.backups = new BackupService(new SqliteMaintenance(database), config.clock());
        this.exporter = new CsvExporter(config.exportsDir(), config.clock());
        this.codes = new SecureCodeGenerator();
        this.seeder = new DemoSeeder(tm, books, copies, members, loans, audit, catalog, memberService, codes,
                config.clock());
    }

    public static AppContext open(AppConfig config) {
        return new AppContext(config, null);
    }

    /** For fault-injection tests: replace the loan repository (e.g. with one that fails mid-transaction). */
    public static AppContext openWithLoanRepository(AppConfig config, LoanRepository loans) {
        return new AppContext(config, loans);
    }
}

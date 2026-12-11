# LAB NOTEBOOK — Java Library Management System
## Software Requirements Specification — وثيقة مواصفات متطلبات البرمجيات

| البند | القيمة |
|---|---|
| الإصدار المستهدف | 1.0.0 |
| تاريخ الوثيقة | 2026-12-09 |
| مالك المشروع | Yahia Ahmed Awne Bulbul |
| الحالة | مواصفات تنفيذية؛ لم يبدأ التحقق من التنفيذ |
| التقنيات | Java LTS (21 مقترح)، Maven، JDBC، SQLite، JUnit 5 |

> **مرجعية النطاق:** لم يُسترجع الكود الأصلي أو المتطلبات السابقة عدا اسم المشروع؛ Java وموضوع إدارة المكتبة مؤكدان بالاسم، وتفاصيل CLI وSQLite والوظائف والسياسات التالية baseline مقترحة.

# 1. الهدف والنطاق
نظام مكتبة محلي يطبق OOP وطبقات Domain/Service/Repository وJDBC والمعاملات والاختبار. إدارة عناوين ونسخ وأعضاء واستعارة وإرجاع وتجديد وبحث وتقارير تأخر. تطبيق CLI عربي أو إنجليزي بسيط (واجهة English أولاً وUnicode لبيانات الكتب)، مستخدم تشغيلي واحد (أمين المكتبة)، لا خادم ويب ولا تسجيل ذاتي ولا غرامات مالية ولا حجز أونلاين ولا دفع ولا نظام مكتبات متعدد الفروع. حماية ملف DB من نظام التشغيل؛ لا ادعاء RBAC أو تشفير DB غير منفذ. أعضاء المكتبة سجلات وليسوا حسابات دخول.

# 2. قواعد العمل والرحلات
أمين المكتبة يبدأ CLI، يضيف كتاباً (عنوان، مؤلف، ISBN اختياري، تصنيف، سنة)، ثم يضيف نسخة برمز inventory فريد، ويسجل عضوًا برقم عضوية. البحث بالعنوان/المؤلف/ISBN/الرمز مع فلاتر availability. عملية الاستعارة: عضو ACTIVE، نسخة AVAILABLE، لا تأخر قائم، أقل من 3 إعارات نشطة، تاريخ الاستحقاق = local date +14 يوماً. المعاملة تغير حالة النسخة إلى LOANED وتضيف loan؛ عند خطأ rollback. الإرجاع يغلق loan ويعيد النسخة AVAILABLE؛ إرجاع مكرر مرفوض دون تعديل. التجديد مرة واحدة فقط قبل/في تاريخ الاستحقاق، يضيف 14 يوماً إلى due_date الحالي، يرفض عند تأخر عضو أو نسخة غير قابلة للتجديد. التأخر إذا `due_date < today` وreturned_at null، أو returned_date > due_date في التقرير التاريخي. لا غرامات. Clock injectable وtimezone config. تعطيل العضو يمنع الاستعارة والتجديد، يسمح بالإرجاع؛ لا حذف تاريخ. سحب نسخة متاح فقط إن لم تكن معارة. أرشفة عنوان عند عدم وجود نسخ نشطة معارة؛ historical loan محفوظ. لا تعديل رقم inventory أو عضوية بعد الاستخدام. كل عملية تغيّر البيانات تسجل event.

# 3. نموذج البيانات والمعمارية
| جدول | الحقول والقيود |
|---|---|
| books | id INTEGER PK، isbn nullable unique normalized، title(1..200)، author(1..150)، category(1..80)، year nullable 1..currentYear+1، archived_at |
| copies | id، book_id FK RESTRICT، inventory_code unique، status AVAILABLE/LOANED/WITHDRAWN، created_at، withdrawn_at |
| members | id، member_no unique، name 1..120، contact nullable 120 (اختياري)، status ACTIVE/INACTIVE، created_at |
| loans | id، copy_id FK، member_id FK، borrowed_at، due_date، returned_at nullable، renewal_count 0..1؛ unique partial index على copy_id WHERE returned_at IS NULL |
| audit_events | id، action، entity_type، entity_id، occurred_at، details منقحة |
| schema_version | version، applied_at، checksum |

ISBN-10/13 normalize remove spaces/hyphens، تحقق checksum عندما يقدم. inventory_code/member_no ASCII `[A-Z0-9-]` بطول 3–32، normalized uppercase، unique. `PRAGMA foreign_keys=ON` على كل connection؛ WAL إن اختُبر، busy_timeout 5s، `BEGIN IMMEDIATE` أو transaction استراتيجية متسقة تمنع استعارة مزدوجة؛ لا SELECT ثم update خارج معاملة. التواريخ ISO-8601، timestamps UTC. جميع SQL باستخدام PreparedStatement؛ sorting fields allowlist. التحقق من حالة النسخة من المعاملة؛ تحقق consistency query بين LOANED وactive loan.

Packages: `com.labnotebook.library.domain` (Book,Copy,Member,Loan, enums)، `application` (CatalogService,MemberService,LoanService,ReportService)، `repository` interfaces، `infrastructure.sqlite` implementations ومهاجرات، `cli` input/menu/format، `config` Clock/DB path. Domain لا يعرف JDBC أو CLI. `pom.xml` وMaven wrapper، `src/main/resources/db/migrations/` و`src/test` مع temp DB. Entities immutable قدر الإمكان، services تنسق transactions، repository methods تستقبل connection في unit of work. exception classes `ValidationException,NotFoundException,ConflictException,StorageException`، لا catch صامت.

# 4. واجهة CLI والعقود
`java -jar library.jar --db ./data/library.db` (المسار configurable)، migration في startup، خيار `--init-demo` صريح لبيانات اصطناعية في DB فارغة فقط. قائمة: 1 Books (add/edit/search/archive)، 2 Copies (add/list/withdraw)، 3 Members (register/edit/deactivate/list)، 4 Borrow، 5 Return، 6 Renew، 7 Reports (active,overdue,member history,inventory summary)، 8 Backup/verify، 0 Exit. الإدخال line-based؛ `cancel` يتراجع بلا تغيير، confirm للعمليات المؤثرة، عرض IDs والأخطاء المفهومة. search pagination 20 rows مع next/previous وsort ثابت. Report CSV اختياري إلزامي للتقارير الأربعة ضمن `exports/`؛ UTF-8، quoting RFC-like، neutralize spreadsheet formulas for user text، timestamps وفلاتر، لا contact غير ضروري. لا overwrite دون تأكيد، output temp ثم atomic rename.

عقود services: `addBook(BookInput)->Book`؛ `addCopy(bookId,code)->Copy`؛ `searchBooks(query,filter,page)->Page<BookSummary>`؛ `registerMember(input)->Member`؛ `borrow(memberNo,inventoryCode)->Loan`؛ `returnLoan(inventoryCode)->Loan`؛ `renewLoan(loanId)->Loan`؛ `getOverdue(asOf)->List<LoanSummary>`؛ `backup(path)` باستخدام آلية SQLite آمنة أو إغلاق DB قبل نسخ الملف؛ verify عبر integrity_check وcounts. لا تستخدم نسخة ملف DB نشطة بطريقة غير متسقة. restore documented إلى ملف جديد مع checksum والتحقق، لا استبدال live تلقائي.

# 5. الأمان والتشغيل
Threats: SQL injection، إدخال غير صالح، ID collision، double-loan، file overwrite، فقد بيانات، CSV formula injection، تسريب contact. controls: prepared queries، CHECK/FK/unique، transaction، allowlist، temp+atomic، restrictive OS file perms، backup وrestore verified، عدم كتابة PII للسجل. لا أسرار أو معلومات شخصية حقيقية في fixtures. Error logs دون stacktrace للمستخدم، تفاصيل تقنية منقحة. Java toolchain pinned، CI `./mvnw verify` واختبار packaging، تشغيل jar في دليل نظيف. قاعدة البيانات ليست مشفرة تلقائياً؛ يوصى بقرص مشفر عند استخدام بيانات حقيقية. لا يستخدم النظام في مؤسسة متعددة المشغلين قبل تصميم الهوية والصلاحيات.

# 6. المتطلبات الوظيفية

كل متطلب إلزامي ضمن الإصدار المحدد، ومعيار القبول ملزم وقابل للاختبار.

| ID | المتطلب | معيار القبول |
|---|---|---|
| FR-01 | تهيئة DB ومهاجرات | إنشاء نظيف وإعادة تشغيل بلا تكرار أو فقد |
| FR-02 | إضافة وتعديل عنوان | validate title/author/ISBN/year، unique ISBN |
| FR-03 | إدارة نسخ | code فريد، ربط عنوان صحيح، حالة قابلة للتدقيق |
| FR-04 | بحث الكتب | نص Unicode وavailability وpagination ثابتة |
| FR-05 | أرشفة عنوان | يمنع إخفاء إعارة نشطة ويحفظ التاريخ |
| FR-06 | تسجيل عضو | member_no فريد، تحقق الطول |
| FR-07 | تعديل وتعطيل عضو | لا استعارة جديدة بعد التعطيل؛ الإرجاع مسموح |
| FR-08 | استعارة | member ACTIVE وcopy AVAILABLE وحد 3 ولا تأخر، transaction |
| FR-09 | إرجاع | إغلاق إعارة واحدة واسترجاع النسخة؛ رفض التكرار |
| FR-10 | تجديد | مرة واحدة، قبل/في due date، إضافة 14 يوماً |
| FR-11 | سحب نسخة | لا سحب نسخة LOANED، سجل تاريخي |
| FR-12 | قائمة الإعارات الحالية | تطابق DB والفلاتر |
| FR-13 | تقرير التأخر | clock fixed وحساب الحدود صحيح |
| FR-14 | تاريخ عضو | يتضمن الإرجاع والتجديد دون تسرب contact |
| FR-15 | تقرير المخزون | counts لكل حالة صحيحة |
| FR-16 | تصدير CSV | quoting/UTF-8/formula neutralization |
| FR-17 | Audit | event للعمليات المؤثرة في نفس المعاملة |
| FR-18 | Backup/restore | نسخة متسقة واستعادة إلى DB جديدة |
| FR-19 | CLI | cancel وinvalid input لا يغيران البيانات |
| FR-20 | Demo seed | صريح، اصطناعي، غير متكرر |

# 7. المتطلبات غير الوظيفية

الأرقام أدناه أهداف هندسية مقترحة، وليست قياسات فعلية.

| ID | المتطلب | معيار القبول |
|---|---|---|
| NFR-01 | سلامة البيانات | FK/unique/check وconsistency query ناجحة |
| NFR-02 | التزامن | محاولتا استعارة النسخة نفسها تعطيان نجاحاً واحداً فقط |
| NFR-03 | الأداء | 10k books و20k copies و50k loans، p95 search≤500ms على 2 vCPU/RAM 4GB/SSD |
| NFR-04 | الأمان | prepared statements ولا SQL raw من الإدخال، CSV آمن |
| NFR-05 | الاستعادة | backup وrestore verified إلى DB جديدة خلال 10 دقائق للحمل المرجعي |
| NFR-06 | قابلية الصيانة | طبقات مفصولة، Domain بلا JDBC، ≥80% line coverage services/domain |
| NFR-07 | التشغيل | JAR قابل للتشغيل من checkout نظيف، migrations versioned |
| NFR-08 | الخصوصية | لا PII في fixtures أو logs؛ file permissions موثقة |

# 8. استراتيجية الاختبار والقبول

تُختبر الوحدات المعزولة أولاً، ثم التكامل الحقيقي، ثم رحلة الاستخدام الكاملة في بيئة نظيفة. تُحفظ بيانات الاختبار الاصطناعية في المستودع، وتُشغّل الاختبارات السلبية وحدود الإدخال وأخطاء الموارد.

| ID | الحالة | النتيجة المتوقعة |
|---|---|---|
| TC-01 | DB جديدة ثم إعادة فتح | schema version صحيح |
| TC-02 | ISBN صحيح وغير صحيح ومكرر | قبول/رفض حسب checksum والunique |
| TC-03 | إضافة نسختين لنفس الكتاب | كودان فريدان وحالتان مستقلتان |
| TC-04 | استعارة عضو نشط | loan واحد وحالة LOANED وdue+14 |
| TC-05 | استعارة نسخة معارة أو عضو معطل | Conflict دون تغيير |
| TC-06 | الإعارة الرابعة أو وجود تأخر | رفض |
| TC-07 | محاولتا borrow متزامنتان | واحدة فقط تنجح |
| TC-08 | إرجاع وإرجاع مكرر | الأولى تنجح والثانية ترفض |
| TC-09 | تجديد مرتين وبعد التأخر | أول صالح فقط |
| TC-10 | clock على يوم الاستحقاق واليوم التالي | ليس متأخراً ثم متأخر |
| TC-11 | سحب نسخة معارة | رفض وحفظ history |
| TC-12 | CSV نص يبدأ = أو + | لا formula نشطة |
| TC-13 | خطأ بعد update قبل insert | rollback كامل |
| TC-14 | backup/restore | integrity_check وcounts متطابقة |
| TC-15 | CLI journey وperformance | التقارير والحمل يجتازان المعايير |

يجب أن تحتوي مصفوفة القبول على جميع FR وNFR، ومسارات تنفيذها ومعرفات اختبارات التحقق ودليل النتيجة. لا تقتصر الاختبارات على الجدول أعلاه، فهو الحد الأدنى.

# 9. مراحل التنفيذ المتتابعة

1. Domain وMaven وschema/migrations وunit tests.
2. Repositories وCatalog/Member services.
3. Loan lifecycle وtransactions واختبارات concurrency.
4. CLI وتقارير وتصدير وbackup/restore.
5. Security/acceptance/packaging وتجربة مستخدم كاملة.

لا تُغلق مرحلة حتى تنجح اختبارات قبولها وتُوثق القيود. لا يُنقل الفشل إلى مرحلة لاحقة من دون توثيق وتعديل الخطة.

# 10. تعريف الإنجاز بنسبة 100%

الإنجاز يعني تنفيذ واختبار جميع المتطلبات الإلزامية في نطاق الإصدار 1.0.0، لا ضمان خلو المنتج من كل عيب مستقبلي. الحالات المعتمدة: NOT STARTED، IMPLEMENTED (لم يتحقق بعد)، PASS، FAIL، NOT EXECUTED. النسبة = عدد FR وNFR التي اجتازت كل اختبارات قبولها ÷ إجمالي FR وNFR × 100. لا يُعلن 100% إن بقي اختبار إلزامي غير منفذ أو فاشل، أو إن لم تتحقق إحدى بوابات التسليم.

بوابات التسليم: تشغيل من بيئة نظيفة وفق README؛ اجتياز الاختبارات الوظيفية والسلبية والأمنية الملائمة؛ التحقق من مخرجات الاستخدام الفعلية؛ عدم وجود عيب مانع معروف؛ اكتمال التوثيق؛ أرشيف مصدر قابل لإعادة البناء. لا تُختلق نتائج ولا يُستبدل الاختبار التشغيلي بفحص الصياغة.

# 11. التسليمات

- Java source وMaven wrapper وJAR executable وmigrations وdemo dataset.
- دليل CLI وERD وOOP class diagram وتقرير المعاملات والاستعادة.
- نماذج التقارير CSV الاصطناعية واختبارات JUnit.
- `README.md` و`docs/SRS.md` و`docs/ARCHITECTURE.md` و`docs/TEST_REPORT.md` و`docs/ACCEPTANCE_MATRIX.md`، مع الإصدارات المثبتة ونتائج الأوامر والقيود.
- أرشيف الإصدار أو tag `v1.0.0`، وسجل التغييرات و`SHA256SUMS`، دون أسرار أو بيانات حقيقية أو ملفات build غير لازمة.

# 12. المراجع التقنية

- Java: https://docs.oracle.com/en/java/ — JDBC: https://docs.oracle.com/javase/tutorial/jdbc/
- SQLite: https://www.sqlite.org/docs.html — Maven: https://maven.apache.org/guides/ — JUnit: https://junit.org/

---
**نهاية الوثيقة.**

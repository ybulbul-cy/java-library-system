package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.application.BookSearch;
import com.labnotebook.library.application.BookSummary;
import com.labnotebook.library.application.Page;
import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.Isbn;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.domain.Text;
import com.labnotebook.library.domain.ValidationException;
import com.labnotebook.library.repository.BookRepository;
import com.labnotebook.library.repository.Tx;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class SqliteBookRepository implements BookRepository {
    private static final String COLUMNS =
            "id, isbn, title, author, category, year, created_at, updated_at, archived_at";

    @Override
    public Book insert(Tx tx, BookInput in, Instant now) {
        long id = Jdbc.insertReturningId(tx,
                "INSERT INTO books (isbn, title, author, category, year, search_key, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id",
                in.isbn(), in.title(), in.author(), in.category(), in.year(), searchKey(in),
                Times.format(now), Times.format(now));
        return findById(tx, id).orElseThrow();
    }

    @Override
    public Book update(Tx tx, long id, BookInput in, Instant now) {
        int n = Jdbc.update(tx,
                "UPDATE books SET isbn = ?, title = ?, author = ?, category = ?, year = ?, search_key = ?, "
                        + "updated_at = ? WHERE id = ?",
                in.isbn(), in.title(), in.author(), in.category(), in.year(), searchKey(in), Times.format(now), id);
        if (n != 1) {
            throw new NotFoundException("title " + id + " not found");
        }
        return findById(tx, id).orElseThrow();
    }

    @Override
    public Optional<Book> findById(Tx tx, long id) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM books WHERE id = ?", SqliteBookRepository::map, id);
    }

    @Override
    public Optional<Book> findByIsbn(Tx tx, String isbn) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM books WHERE isbn = ?", SqliteBookRepository::map, isbn);
    }

    @Override
    public Book archive(Tx tx, long id, Instant now) {
        Jdbc.update(tx, "UPDATE books SET archived_at = ?, updated_at = ? WHERE id = ? AND archived_at IS NULL",
                Times.format(now), Times.format(now), id);
        return findById(tx, id).orElseThrow(() -> new NotFoundException("title " + id + " not found"));
    }

    @Override
    public long count(Tx tx) {
        return Jdbc.queryLong(tx, "SELECT count(*) FROM books");
    }

    @Override
    public Page<BookSummary> search(Tx tx, BookSearch search, int pageIndex, int pageSize) {
        int page = Math.max(0, pageIndex);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> params = new ArrayList<>();
        String text = search.text() == null ? "" : search.text().strip();
        if (!text.isEmpty()) {
            text = text.codePoints().filter(cp -> !Character.isISOControl(cp))
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
            where.append(" AND (b.search_key LIKE ? ESCAPE '\\' OR b.isbn LIKE ? ESCAPE '\\' OR b.isbn = ?"
                    + " OR EXISTS (SELECT 1 FROM copies c WHERE c.book_id = b.id AND c.inventory_code LIKE ? ESCAPE '\\'))");
            params.add(Jdbc.likeContains(Text.searchKey(text)));
            params.add(Jdbc.likeContains(text.replace(" ", "").replace("-", "")));
            params.add(isbnOrNull(text));
            params.add(Jdbc.likeContains(text.toUpperCase(Locale.ROOT)));
        }
        if (!search.includeArchived()) {
            where.append(" AND b.archived_at IS NULL");
        }
        switch (search.availability()) {
            case AVAILABLE_NOW -> where.append(
                    " AND EXISTS (SELECT 1 FROM copies c WHERE c.book_id = b.id AND c.status = 'AVAILABLE')");
            case NONE_AVAILABLE -> where.append(
                    " AND NOT EXISTS (SELECT 1 FROM copies c WHERE c.book_id = b.id AND c.status = 'AVAILABLE')");
            case ANY -> { }
        }
        long total = Jdbc.queryLong(tx, "SELECT count(*) FROM books b" + where, params.toArray());
        String order = switch (search.sort()) {
            case TITLE -> " ORDER BY b.title COLLATE NOCASE, b.id";
            case AUTHOR -> " ORDER BY b.author COLLATE NOCASE, b.title COLLATE NOCASE, b.id";
            case YEAR -> " ORDER BY b.year IS NULL, b.year, b.title COLLATE NOCASE, b.id";
            case NEWEST -> " ORDER BY b.id DESC";
        };
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageSize);
        pageParams.add((long) page * pageSize);
        List<BookSummary> items = Jdbc.query(tx,
                "SELECT b.id, b.isbn, b.title, b.author, b.category, b.year, b.archived_at,"
                        + " (SELECT count(*) FROM copies c WHERE c.book_id = b.id AND c.status = 'AVAILABLE') AS av,"
                        + " (SELECT count(*) FROM copies c WHERE c.book_id = b.id AND c.status = 'LOANED') AS lo,"
                        + " (SELECT count(*) FROM copies c WHERE c.book_id = b.id AND c.status = 'WITHDRAWN') AS wd"
                        + " FROM books b" + where + order + " LIMIT ? OFFSET ?",
                rs -> new BookSummary(rs.getLong("id"), rs.getString("isbn"), rs.getString("title"),
                        rs.getString("author"), rs.getString("category"), Jdbc.nullableInt(rs, "year"),
                        rs.getString("archived_at") != null, rs.getInt("av"), rs.getInt("lo"), rs.getInt("wd")),
                pageParams.toArray());
        return new Page<>(items, page, pageSize, total);
    }

    private static String isbnOrNull(String text) {
        try {
            return Isbn.normalize(text).orElse(null);
        } catch (ValidationException e) {
            return null;
        }
    }

    static String searchKey(BookInput in) {
        return Text.searchKey(in.title()) + "\n" + Text.searchKey(in.author());
    }

    private static Book map(ResultSet rs) throws SQLException {
        return new Book(rs.getLong("id"), rs.getString("isbn"), rs.getString("title"), rs.getString("author"),
                rs.getString("category"), Jdbc.nullableInt(rs, "year"), Times.parseInstant(rs.getString("created_at")),
                Times.parseInstant(rs.getString("updated_at")), Times.parseInstant(rs.getString("archived_at")));
    }
}

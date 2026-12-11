package com.labnotebook.library.repository;

import com.labnotebook.library.application.BookSearch;
import com.labnotebook.library.application.BookSummary;
import com.labnotebook.library.application.Page;
import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.BookInput;

import java.time.Instant;
import java.util.Optional;

public interface BookRepository {
    Book insert(Tx tx, BookInput input, Instant now);

    Book update(Tx tx, long id, BookInput input, Instant now);

    Optional<Book> findById(Tx tx, long id);

    Optional<Book> findByIsbn(Tx tx, String isbn);

    Book archive(Tx tx, long id, Instant now);

    Page<BookSummary> search(Tx tx, BookSearch search, int pageIndex, int pageSize);

    long count(Tx tx);
}

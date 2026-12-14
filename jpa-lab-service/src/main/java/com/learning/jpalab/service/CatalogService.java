package com.learning.jpalab.service;

import com.learning.jpalab.dto.LibraryDtos.*;
import com.learning.jpalab.entity.Author;
import com.learning.jpalab.entity.Book;
import com.learning.jpalab.entity.Publisher;
import com.learning.jpalab.repository.AuthorRepository;
import com.learning.jpalab.repository.BookRepository;
import com.learning.jpalab.repository.PublisherRepository;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class CatalogService {

    private final BookRepository books;
    private final AuthorRepository authors;
    private final PublisherRepository publishers;

    public CatalogService(BookRepository books, AuthorRepository authors, PublisherRepository publishers) {
        this.books = books;
        this.authors = authors;
        this.publishers = publishers;
    }

    public PageResponse<NameResponse> publishers(int page, int size) {
        return PageSupport.response(publishers.findAll(PageSupport.page(page, size))
                .map(publisher -> new NameResponse(publisher.getId(), publisher.getName())));
    }

    public PageResponse<NameResponse> authors(int page, int size) {
        return PageSupport.response(authors.findAll(PageSupport.page(page, size))
                .map(author -> new NameResponse(author.getId(), author.getName())));
    }

    @Transactional
    public NameResponse createPublisher(CreateName request) {
        Publisher publisher = publishers.save(new Publisher(request.name().trim()));
        return new NameResponse(publisher.getId(), publisher.getName());
    }

    @Transactional
    public NameResponse createAuthor(CreateName request) {
        Author author = authors.save(new Author(request.name().trim()));
        return new NameResponse(author.getId(), author.getName());
    }

    public PageResponse<BookResponse> books(int page, int size) {
        // Page only the parent IDs; never paginate a collection fetch join.
        Page<Long> ids = books.findPageIds(PageSupport.page(page, size));
        if (ids.isEmpty()) {
            return new PageResponse<>(List.of(), ids.getNumber(), ids.getSize(), ids.getTotalElements(), ids.getTotalPages());
        }

        Map<Long, Book> byId = books.findWithDetails(ids.getContent()).stream()
                .collect(Collectors.toMap(Book::getId, Function.identity()));

        // An IN query does not preserve the order of the original page.
        return PageSupport.response(ids.map(id -> response(byId.get(id))));
    }

    public BookResponse book(Long id) {
        return response(findBook(id));
    }

    @Transactional
    public BookResponse createBook(CreateBook request) {
        Publisher publisher = publishers.findById(request.publisherId())
                .orElseThrow(() -> notFound("Publisher"));

        List<Author> selectedAuthors = authors.findAllById(request.authorIds());
        if (selectedAuthors.size() != request.authorIds().size()) {
            throw notFound("Author");
        }

        Book book = new Book(
                request.title().trim(),
                request.isbn().trim(),
                publisher,
                new LinkedHashSet<>(selectedAuthors),
                request.totalCopies(),
                request.totalCopies()
        );

        return response(books.save(book));
    }

    @Transactional
    public BookResponse updateTitle(Long id, UpdateTitle request) {
        Book book = findBook(id);
        book.setTitle(request.title().trim());

        // Dirty checking updates the managed entity; flush also updates its version before mapping.
        books.flush();
        return response(book);
    }

    private Book findBook(Long id) {
        return books.findWithDetails(List.of(id)).stream()
                .findFirst()
                .orElseThrow(() -> notFound("Book"));
    }

    private BookResponse response(Book book) {
        Publisher publisher = book.getPublisher();
        List<NameResponse> bookAuthors = book.getAuthors().stream()
                .sorted(Comparator.comparing(Author::getId))
                .map(author -> new NameResponse(author.getId(), author.getName()))
                .toList();

        return new BookResponse(
                book.getId(),
                book.getTitle(),
                book.getIsbn(),
                new NameResponse(publisher.getId(), publisher.getName()),
                bookAuthors,
                book.getTotalCopies(),
                book.getAvailableCopies(),
                book.getVersion()
        );
    }

    private ResponseStatusException notFound(String resource) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, resource + " not found");
    }
}

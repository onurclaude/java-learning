package com.learning.jpalab.controller;

import com.learning.jpalab.dto.LibraryDtos.*;
import com.learning.jpalab.service.CatalogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/library")
public class CatalogController {

    private final CatalogService service;

    public CatalogController(CatalogService service) {
        this.service = service;
    }

    @GetMapping("/publishers")
    public PageResponse<NameResponse> publishers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.publishers(page, size);
    }

    @PostMapping("/publishers")
    @ResponseStatus(HttpStatus.CREATED)
    public NameResponse createPublisher(@Valid @RequestBody CreateName request) {
        return service.createPublisher(request);
    }

    @GetMapping("/authors")
    public PageResponse<NameResponse> authors(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.authors(page, size);
    }

    @PostMapping("/authors")
    @ResponseStatus(HttpStatus.CREATED)
    public NameResponse createAuthor(@Valid @RequestBody CreateName request) {
        return service.createAuthor(request);
    }

    @GetMapping("/books")
    public PageResponse<BookResponse> books(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.books(page, size);
    }

    @GetMapping("/books/{id}")
    public BookResponse book(@PathVariable Long id) {
        return service.book(id);
    }

    @PostMapping("/books")
    @ResponseStatus(HttpStatus.CREATED)
    public BookResponse createBook(@Valid @RequestBody CreateBook request) {
        return service.createBook(request);
    }

    @PutMapping("/books/{id}/title")
    public BookResponse updateTitle(@PathVariable Long id, @Valid @RequestBody UpdateTitle request) {
        return service.updateTitle(id, request);
    }
}

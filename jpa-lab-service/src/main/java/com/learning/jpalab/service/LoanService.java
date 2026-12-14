package com.learning.jpalab.service;

import com.learning.jpalab.dto.LibraryDtos.*;
import com.learning.jpalab.entity.Book;
import com.learning.jpalab.entity.Loan;
import com.learning.jpalab.entity.Member;
import com.learning.jpalab.repository.BookRepository;
import com.learning.jpalab.repository.LoanRepository;
import com.learning.jpalab.repository.MemberRepository;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class LoanService {

    private final LoanRepository loans;
    private final BookRepository books;
    private final MemberRepository members;

    public LoanService(LoanRepository loans, BookRepository books, MemberRepository members) {
        this.loans = loans;
        this.books = books;
        this.members = members;
    }

    public PageResponse<LoanResponse> loans(int page, int size) {
        return PageSupport.response(loans.findPageWithDetails(PageSupport.page(page, size)).map(this::response));
    }

    @Transactional
    public LoanResponse borrow(CreateLoan request) {
        Member member = members.findById(request.memberId())
                .orElseThrow(() -> notFound("Member"));

        // Lock the inventory row before checking or changing stock.
        Book book = lockBook(request.bookId());
        if (loans.existsByMemberIdAndBookIdAndReturnedAtIsNull(member.getId(), book.getId())) {
            throw conflict("Member already has an active loan for this book");
        }
        if (book.getAvailableCopies() == 0) {
            throw conflict("No available copies");
        }

        book.setAvailableCopies(book.getAvailableCopies() - 1);
        Loan loan = loans.save(new Loan(member, book, Instant.now()));

        // Stock change and loan insert commit or roll back together.
        return response(loan);
    }

    @Transactional
    public LoanResponse returnBook(Long loanId) {
        Loan loan = loans.findForUpdate(loanId).orElseThrow(() -> notFound("Loan"));

        if (loan.getReturnedAt() != null) {
            return response(loan);
        }

        Book book = lockBook(loan.getBook().getId());
        book.setAvailableCopies(book.getAvailableCopies() + 1);
        loan.setReturnedAt(Instant.now());
        return response(loan);
    }

    private Book lockBook(Long id) {
        return books.findForUpdate(id).orElseThrow(() -> notFound("Book"));
    }

    private LoanResponse response(Loan loan) {
        return new LoanResponse(
                loan.getId(),
                loan.getMember().getId(),
                loan.getMember().getName(),
                loan.getBook().getId(),
                loan.getBook().getTitle(),
                loan.getBorrowedAt(),
                loan.getReturnedAt()
        );
    }

    private ResponseStatusException notFound(String resource) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, resource + " not found");
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}

package com.learning.jpalab.repository;

import com.learning.jpalab.entity.Book;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookRepository extends JpaRepository<Book, Long> {

    @Query(value = "select b.id from Book b", countQuery = "select count(b) from Book b")
    Page<Long> findPageIds(Pageable pageable);

    @Query("""
            select distinct b from Book b
            join fetch b.publisher
            left join fetch b.authors
            where b.id in :ids
            """)
    List<Book> findWithDetails(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Book b where b.id = :id")
    Optional<Book> findForUpdate(@Param("id") Long id);
}

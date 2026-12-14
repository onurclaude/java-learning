INSERT INTO publishers(id, name)
SELECT n, 'Publisher ' || n FROM generate_series(1, 10) AS n;

INSERT INTO authors(id, name)
SELECT n, 'Author ' || n FROM generate_series(1, 30) AS n;

INSERT INTO books(id, title, isbn, publisher_id, total_copies, available_copies)
SELECT n, 'Book ' || n, '978000000' || lpad(n::text, 4, '0'), 1 + (n - 1) % 10,
       5, CASE WHEN n <= 20 THEN 4 ELSE 5 END
FROM generate_series(1, 100) AS n;

INSERT INTO book_authors(book_id, author_id)
SELECT n, 1 + (n - 1) % 30 FROM generate_series(1, 100) AS n
UNION ALL
SELECT n, 1 + (n + 4) % 30 FROM generate_series(1, 100) AS n;

INSERT INTO member_profiles(id, phone, address)
SELECT n, '555000' || lpad(n::text, 4, '0'), 'Sample address ' || n FROM generate_series(1, 20) AS n;

INSERT INTO members(id, name, email, profile_id)
SELECT n, 'Member ' || n, 'member' || n || '@example.invalid', n FROM generate_series(1, 20) AS n;

INSERT INTO loans(id, member_id, book_id, borrowed_at, returned_at)
SELECT n, n, n, now() - interval '3 days', NULL::timestamptz FROM generate_series(1, 20) AS n
UNION ALL
SELECT n + 20, n, n + 20, now() - interval '20 days', now() - interval '10 days'
FROM generate_series(1, 20) AS n;

SELECT setval(pg_get_serial_sequence('publishers', 'id'), (SELECT max(id) FROM publishers));
SELECT setval(pg_get_serial_sequence('authors', 'id'), (SELECT max(id) FROM authors));
SELECT setval(pg_get_serial_sequence('books', 'id'), (SELECT max(id) FROM books));
SELECT setval(pg_get_serial_sequence('member_profiles', 'id'), (SELECT max(id) FROM member_profiles));
SELECT setval(pg_get_serial_sequence('members', 'id'), (SELECT max(id) FROM members));
SELECT setval(pg_get_serial_sequence('loans', 'id'), (SELECT max(id) FROM loans));

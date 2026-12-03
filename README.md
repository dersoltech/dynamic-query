# DynamicQuery

A small, dependency-free Java library for building SQL **at runtime** with a fluent API.

DynamicQuery only *generates* SQL (and bind parameters). It never opens a connection, so database
access, connection pooling, and transaction management stay entirely in your application, using
whatever you already have: plain JDBC, Spring `JdbcTemplate`, HikariCP, etc.

## Why?

JPA's Criteria API and jOOQ are excellent when the shape of a query is known at compile time. They
are awkward when it is not, for example when:

- the columns, filters, and sort orders come from user input, configuration, or another system;
- a single query mixes columns from tables of different "type roots" (joined tables that don't share
  one entity or generated record type);
- you don't want generated metamodels or code generation just to build an ad hoc query.

DynamicQuery treats tables and columns as plain strings, so you can compose queries freely and get
back a SQL string plus an ordered parameter list.

## Features

- **Fluent builders** for `SELECT`, `INSERT` (single and multi-row), `UPDATE`, and `DELETE`
- **Rich `WHERE` API**: `where`, `orWhere`, `whereIn`, `whereNotIn`, `whereNull`, `whereNotNull`,
  `whereLike`, `whereNotLike`, `whereColumn` (column-to-column comparison), and raw fragments via
  `whereRaw`
- **Subqueries**: `whereIn` / `whereNotIn` (and their `or` forms) accept a `QueryBuilder`, and
  `whereExists` / `whereNotExists` (and their `or` forms) take one; subquery parameters are merged
  into the outer query in placeholder order
- **Safe LIKE helpers**: `whereContains`, `whereStartsWith`, `whereEndsWith` escape `%`, `_`, and `!`
  in the supplied value and add an `ESCAPE '!'` clause, which works unchanged on every supported
  database
- **Joins**: `INNER`, `LEFT`, `RIGHT`, and `CROSS`, by table name or by model class
- **`GROUP BY` / `HAVING`**, `DISTINCT`, `ORDER BY`, `LIMIT`, and `OFFSET`
- **Two output modes**: `sql()` for inlined literals, `parameterizedSql()` for `?` placeholders plus an
  ordered, unmodifiable parameter list
- **Count queries**: `countSql()` / `parameterizedCountSql()` turn a `SELECT` into
  `SELECT COUNT(*) AS aggregate ...` for pagination totals
- **Optional model annotations** (`@Model`, `@Column`, `@SoftDeleted`) to resolve table names from
  classes
- **Automatic soft-delete filtering** for `@SoftDeleted` models, including joined tables, with
  `withDeleted()` and `onlyDeleted()` overrides
- **No runtime dependencies**, no code generation, no connection handling
- Requires **Java 21+**

## Installation

The project is not yet published to a public repository. Build and install it locally:

```bash
mvn clean install              # snapshot build (default): 1.0-SNAPSHOT
mvn clean install -Prelease    # release build: 1.0, plus sources and javadoc jars
```

The base version is the `revision` property in `pom.xml`; the active profile
(`snapshot` by default, or `release`) decides whether `-SNAPSHOT` is appended.

Then add it to your project:

```xml
<dependency>
    <groupId>com.dersoltech</groupId>
    <artifactId>dynamic-query</artifactId>
    <version>1.0-SNAPSHOT</version>
</dependency>
```

## Usage

Everything starts from the static `DynamicQuery` class.

### SELECT

```java
import com.dersoltech.dynamicquery.DynamicQuery;

String sql = DynamicQuery.table("users")
        .select("id", "name", "email")
        .where("active", true)
        .where("age", ">", 21)
        .orderBy("name")
        .limit(25)
        .sql();
// SELECT id, name, email FROM users WHERE active = TRUE AND age > 21 ORDER BY name ASC LIMIT 25
```

### Parameterized queries (recommended)

Use `parameterizedSql()` whenever values come from outside your code. Values become `?` placeholders
and are returned in order, ready for a `PreparedStatement`.

```java
ParameterizedQuery pq = DynamicQuery.table("users")
        .where("active", true)
        .whereIn("role", List.of("admin", "editor"))
        .whereContains("name", "smith")
        .parameterizedSql();

pq.sql();         // SELECT * FROM users WHERE active = ? AND role IN (?, ?) AND name LIKE ? ESCAPE '!'
pq.parameters();  // [true, "admin", "editor", "%smith%"]
```

Executing it with plain JDBC (you own the connection and pool):

```java
try (Connection conn = dataSource.getConnection();
     PreparedStatement ps = conn.prepareStatement(pq.sql())) {

    List<Object> params = pq.parameters();
    for (int i = 0; i < params.size(); i++) {
        ps.setObject(i + 1, params.get(i));
    }
    try (ResultSet rs = ps.executeQuery()) {
        // map rows...
    }
}
```

### Count queries

`countSql()` and `parameterizedCountSql()` count the rows the query would return, which is useful
for a pagination total. `ORDER BY`, `LIMIT`, and `OFFSET` are ignored; joins, `WHERE`, and
soft-delete filters are kept. The result has one column, `aggregate`.

```java
QueryBuilder query = DynamicQuery.table("users")
        .where("active", true)
        .orderBy("name")
        .limit(25)
        .offset(50);

query.parameterizedSql().sql();       // SELECT * FROM users WHERE active = ? ORDER BY name ASC LIMIT 25 OFFSET 50
query.parameterizedCountSql().sql();  // SELECT COUNT(*) AS aggregate FROM users WHERE active = ?
```

When the query uses `DISTINCT`, `GROUP BY`, or `HAVING`, a plain `COUNT(*)` would count duplicate rows
or return one count per group, so the query is wrapped instead:

```java
DynamicQuery.table("orders")
        .select("user_id")
        .groupBy("user_id")
        .countSql();
// SELECT COUNT(*) AS aggregate FROM (SELECT user_id FROM orders GROUP BY user_id) aggregate_table
```

The wrapped query keeps its column list, so its column names must be unique (most databases reject
duplicate names in a derived table, e.g. `SELECT *` over a join where both tables have an `id`).

### Subqueries

`whereIn`, `whereNotIn`, `orWhereIn`, and `orWhereNotIn` also accept a `QueryBuilder`. With
`parameterizedSql()`, the subquery's parameters are inserted at the subquery's position, so the
combined list matches the placeholders left to right. Subqueries can be nested.

```java
QueryBuilder bigSpenders = DynamicQuery.table("orders")
        .select("user_id")
        .where("status", "paid")
        .groupBy("user_id")
        .having("SUM(total)", ">", 1000);

ParameterizedQuery pq = DynamicQuery.table("users")
        .where("active", true)
        .whereIn("id", bigSpenders)
        .where("country", "NZ")
        .parameterizedSql();

pq.sql();
// SELECT * FROM users WHERE active = ?
//   AND id IN (SELECT user_id FROM orders WHERE status = ? GROUP BY user_id HAVING SUM(total) > ?)
//   AND country = ?
pq.parameters();  // [true, "paid", 1000, "NZ"]
```

`whereExists`, `whereNotExists`, `orWhereExists`, and `orWhereNotExists` work the same way. To
correlate the subquery with the outer query, compare columns with `whereColumn` on the subquery
(`where("orders.user_id", "users.id")` would compare against the string `'users.id'` instead):

```java
QueryBuilder paidOrders = DynamicQuery.table("orders")
        .select("1")
        .whereColumn("orders.user_id", "users.id")
        .where("orders.status", "paid");

ParameterizedQuery pq = DynamicQuery.table("users")
        .where("active", true)
        .whereExists(paidOrders)
        .parameterizedSql();

pq.sql();
// SELECT * FROM users WHERE active = ?
//   AND EXISTS (SELECT 1 FROM orders WHERE orders.user_id = users.id AND orders.status = ?)
pq.parameters();  // [true, "paid"]
```

The subquery is held by reference, so changes made to it after it is passed in show up in the outer
query. A query cannot be used as its own subquery, directly or through nesting: doing so throws
`IllegalArgumentException`.

### Building queries dynamically

Because every call just appends to the builder, conditional logic is trivial, including joins across
unrelated tables:

```java
QueryBuilder q = DynamicQuery.table("users")
        .select("users.id", "users.first_name", "COUNT(orders.id) AS order_count")
        .leftJoin("orders", "users.id", "=", "orders.user_id");

if (filters.onlyActive()) {
    q.where("users.active", true);
}
if (!filters.roles().isEmpty()) {
    q.whereIn("users.role", filters.roles());
}
if (filters.search() != null) {
    q.whereContains("users.first_name", filters.search());
}

ParameterizedQuery pq = q
        .groupBy("users.id", "users.first_name")
        .having("COUNT(orders.id)", ">=", 1)
        .orderByDesc("order_count")
        .limit(25)
        .offset(50)
        .parameterizedSql();
```

### INSERT, UPDATE, DELETE

```java
// Single row (column order follows the map's iteration order)
Map<String, Object> row = new LinkedHashMap<>();
row.put("name", "Alice");
row.put("email", "alice@example.com");
DynamicQuery.insert("users", row).parameterizedSql();
// INSERT INTO users (name, email) VALUES (?, ?)

// Multi-row
DynamicQuery.insertBatch("users", List.of(rowA, rowB)).parameterizedSql();
// INSERT INTO users (name, email) VALUES (?, ?), (?, ?)

// UPDATE (SET parameters come before WHERE parameters)
DynamicQuery.update("users")
        .set("active", false)
        .where("id", 42)
        .parameterizedSql();
// UPDATE users SET active = ? WHERE id = ?

// DELETE
DynamicQuery.delete("sessions")
        .whereContains("user_agent", "bot")
        .sql();
// DELETE FROM sessions WHERE user_agent LIKE '%bot%' ESCAPE '!'
```

### Model annotations (optional)

Annotate a class to resolve table names from it instead of passing strings.

```java
@Model(table = "users")        // table defaults to snake_case plural of the class name if omitted
@SoftDeleted                   // soft-delete column defaults to deleted_at
class User {
    @Column(name = "user_id") private Long id;
    @Column private String email;
}

@Model(table = "orders")
@SoftDeleted(column = "removed_at")
class Order {}

DynamicQuery.from(User.class).where("active", true).sql();
// SELECT * FROM users WHERE users.deleted_at IS NULL AND active = TRUE

DynamicQuery.from(User.class)
        .join(Order.class, "users.user_id", "=", "orders.user_id")
        .sql();
// SELECT * FROM users
//   INNER JOIN orders ON users.user_id = orders.user_id AND orders.removed_at IS NULL
//   WHERE users.deleted_at IS NULL

DynamicQuery.from(User.class).withDeleted().sql();   // include soft-deleted rows
DynamicQuery.from(User.class).onlyDeleted().sql();   // only soft-deleted rows
```

Soft-delete filtering applies to models resolved from classes. `DynamicQuery.table("...")` and
string-based joins never add it.

## Things to know

- **Identifiers are not escaped.** Table names, column names (including expressions such as
  `GROUP_CONCAT(...)`), and raw fragments (`whereRaw`, `havingRaw`, `select(...)`) are written into
  the SQL as given. Never pass untrusted input as an identifier or raw fragment; validate or
  allow-list it first.
- **Operators are validated.** `where` / `orWhere` and `having` / `orHaving` accept `=`, `<>`, `!=`,
  `<`, `<=`, `>`, `>=`, `LIKE`, `NOT LIKE`, `ILIKE`, and `NOT ILIKE` (case-insensitive, upper-cased
  in the output). Join operators are limited to the comparisons. Anything else throws
  `IllegalArgumentException`; use `whereRaw` / `havingRaw` for other operators such as `BETWEEN`.
- **`whereColumn` / `orWhereColumn` also validate both columns**, rejecting anything other than a
  plain (optionally qualified or quoted) column reference. That stops injection, but a valid name
  can still point at any column, so allow-list untrusted names anyway.
- **Prefer `parameterizedSql()`.** `sql()` inlines literals (escaping single quotes) and is intended
  for logging, debugging, and tests. `LIMIT` and `OFFSET` are always emitted as literals.
- **`sql()` does not escape backslashes.** MySQL and MariaDB treat `\` inside string literals as an
  escape character by default (unless `NO_BACKSLASH_ESCAPES` is enabled), so a value such as
  `C:\tmp` is misread there, and a value ending in `\` can break the statement. Never run `sql()`
  output built from untrusted input; `parameterizedSql()` is unaffected.
- **Builders are not thread-safe**, but `sql()` / `parameterizedSql()` (and the `count` variants) can be
  called repeatedly and do not consume the builder.
- `update(...)` without any `set(...)` throws `IllegalStateException`; `insertBatch` with no rows
  throws `IllegalArgumentException`.
- `update` and `delete` without a `WHERE` clause affect every row, so add conditions deliberately.
- `LIMIT`/`OFFSET` syntax follows the builder's dialect, set with `.dialect(SqlDialect.X)`. The default,
  `GENERIC`, emits `LIMIT n OFFSET m` (each part only when set). `MYSQL`, `MARIADB`, and `SQLITE` add a
  "no limit" `LIMIT` when only an offset is set. `SQL_STANDARD` and `ORACLE` emit
  `OFFSET m ROWS FETCH FIRST n ROWS ONLY`. `SQL_SERVER` emits the same form, always includes the
  `OFFSET`, and throws `IllegalStateException` if there is no `ORDER BY`. No other syntax is
  dialect-specific yet.

## Building

```bash
mvn test      # run the unit tests
mvn verify    # also checks license headers on source files
```

## License

Licensed under the [Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0.txt).

/*
 * Copyright 2026 David Robertson
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.dersoltech.dynamicquery.enums;

/**
 * SQL dialect used to render dialect-specific syntax, currently the
 * row-limiting (LIMIT / OFFSET) clause of a SELECT.
 *
 * <table>
 *   <caption>Row-limiting syntax per dialect</caption>
 *   <tr><th>Dialect</th><th>limit + offset</th><th>limit only</th><th>offset only</th></tr>
 *   <tr><td>{@link #GENERIC}, {@link #POSTGRESQL}, {@link #H2}</td>
 *       <td>{@code LIMIT n OFFSET m}</td><td>{@code LIMIT n}</td><td>{@code OFFSET m}</td></tr>
 *   <tr><td>{@link #MYSQL}, {@link #MARIADB}</td>
 *       <td>{@code LIMIT n OFFSET m}</td><td>{@code LIMIT n}</td>
 *       <td>{@code LIMIT 18446744073709551615 OFFSET m}</td></tr>
 *   <tr><td>{@link #SQLITE}</td>
 *       <td>{@code LIMIT n OFFSET m}</td><td>{@code LIMIT n}</td><td>{@code LIMIT -1 OFFSET m}</td></tr>
 *   <tr><td>{@link #SQL_STANDARD}, {@link #ORACLE}</td>
 *       <td>{@code OFFSET m ROWS FETCH FIRST n ROWS ONLY}</td>
 *       <td>{@code FETCH FIRST n ROWS ONLY}</td><td>{@code OFFSET m ROWS}</td></tr>
 *   <tr><td>{@link #SQL_SERVER}</td>
 *       <td>{@code OFFSET m ROWS FETCH FIRST n ROWS ONLY}</td>
 *       <td>{@code OFFSET 0 ROWS FETCH FIRST n ROWS ONLY}</td><td>{@code OFFSET m ROWS}</td></tr>
 * </table>
 */
public enum SqlDialect {
    /**
     * Plain {@code LIMIT} / {@code OFFSET}, each emitted independently. The default,
     * matching the builder's output before dialects were introduced.
     *
     * <p>Despite the name, this is not portable SQL: {@code LIMIT} is a widely
     * supported extension, not part of the SQL standard, and SQL Server, Oracle and
     * DB2 reject it. MySQL, MariaDB and SQLite also reject an {@code OFFSET} without
     * a {@code LIMIT}. For the SQL-standard syntax, use {@link #SQL_STANDARD}.
     */
    GENERIC,
    /** SQL:2008 {@code OFFSET ... ROWS} / {@code FETCH FIRST ... ROWS ONLY} (e.g. DB2, Derby). */
    SQL_STANDARD,
    /** PostgreSQL. */
    POSTGRESQL,
    /** H2. */
    H2,
    /** MySQL; an OFFSET without a LIMIT gets the maximum row count as its LIMIT. */
    MYSQL,
    /** MariaDB; an OFFSET without a LIMIT gets the maximum row count as its LIMIT. */
    MARIADB,
    /** SQLite; an OFFSET without a LIMIT gets {@code LIMIT -1}. */
    SQLITE,
    /** Oracle 12c and later, using the SQL-standard syntax. */
    ORACLE,
    /** SQL Server 2012 and later; row limiting requires an ORDER BY. */
    SQL_SERVER
}

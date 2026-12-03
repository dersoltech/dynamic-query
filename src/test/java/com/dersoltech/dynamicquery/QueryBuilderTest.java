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
package com.dersoltech.dynamicquery;

import com.dersoltech.dynamicquery.annotations.Column;
import com.dersoltech.dynamicquery.annotations.Model;
import com.dersoltech.dynamicquery.annotations.SoftDeleted;
import com.dersoltech.dynamicquery.builder.ParameterizedQuery;
import com.dersoltech.dynamicquery.builder.QueryBuilder;
import com.dersoltech.dynamicquery.enums.SqlDialect;
import com.dersoltech.dynamicquery.util.ModelInspector;
import com.dersoltech.dynamicquery.util.SqlFormatter;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QueryBuilderTest {

    // -------------------------------------------------------------------------
    // Sample model fixtures
    // -------------------------------------------------------------------------

    @Model(table = "users")
    static class User {
        @Column(name = "user_id") private Long id;
        @Column(name = "first_name") private String firstName;
        @Column private String email;   // uses field name as column name
        private String ignored;         // no @Column — should not appear in mappings
    }

    @Model   // no explicit table → derived from class name
    static class OrderItem {
        @Column(name = "order_item_id") private Long id;
    }

    static class NoAnnotation {}

    // Soft-delete fixtures
    @Model(table = "users")  @SoftDeleted
    static class SoftUser {}

    @Model(table = "orders") @SoftDeleted(column = "removed_at")
    static class SoftOrder {}

    @Model(table = "products") // no @SoftDeleted — used in mixed-join tests
    static class Product {}

    // -------------------------------------------------------------------------
    // ModelInspector tests
    // -------------------------------------------------------------------------

    @Test
    void getTableName_usesExplicitTableAttribute() {
        assertEquals("users", ModelInspector.getTableName(User.class));
    }

    @Test
    void getTableName_derivesFromClassName() {
        assertEquals("order_items", ModelInspector.getTableName(OrderItem.class));
    }

    @Test
    void getTableName_throwsWhenNoAnnotation() {
        assertThrows(IllegalArgumentException.class,
                () -> ModelInspector.getTableName(NoAnnotation.class));
    }

    @Test
    void getColumnMappings_resolvesAnnotatedFields() {
        var mappings = ModelInspector.getColumnMappings(User.class);
        assertEquals("user_id",    mappings.get("id"));
        assertEquals("first_name", mappings.get("firstName"));
        assertEquals("email",      mappings.get("email"));
        assertFalse(mappings.containsKey("ignored"));
    }

    // -------------------------------------------------------------------------
    // DynamicQuery.from / DynamicQuery.table
    // -------------------------------------------------------------------------

    @Test
    void from_resolvesTableFromAnnotation() {
        String sql = DynamicQuery.from(User.class).sql();
        assertTrue(sql.startsWith("SELECT * FROM users"));
    }

    @Test
    void table_usesRawTableName() {
        String sql = DynamicQuery.table("audit_logs").sql();
        assertEquals("SELECT * FROM audit_logs", sql);
    }

    // -------------------------------------------------------------------------
    // SELECT
    // -------------------------------------------------------------------------

    @Test
    void select_specifiedColumns() {
        String sql = DynamicQuery.table("users")
                .select("id", "name", "email")
                .sql();
        assertEquals("SELECT id, name, email FROM users", sql);
    }

    @Test
    void select_distinct() {
        String sql = DynamicQuery.table("users")
                .select("country")
                .distinct()
                .sql();
        assertEquals("SELECT DISTINCT country FROM users", sql);
    }

    @Test
    void addSelect_appendsColumns() {
        String sql = DynamicQuery.table("users")
                .select("id", "name")
                .addSelect("email")
                .sql();
        assertEquals("SELECT id, name, email FROM users", sql);
    }

    // -------------------------------------------------------------------------
    // WHERE
    // -------------------------------------------------------------------------

    @Test
    void where_equalityShorthand() {
        String sql = DynamicQuery.table("users")
                .where("active", true)
                .sql();
        assertEquals("SELECT * FROM users WHERE active = TRUE", sql);
    }

    @Test
    void where_explicitOperator() {
        String sql = DynamicQuery.table("users")
                .where("age", ">", 18)
                .sql();
        assertEquals("SELECT * FROM users WHERE age > 18", sql);
    }

    @Test
    void where_stringValue_isSingleQuoted() {
        String sql = DynamicQuery.table("users")
                .where("name", "=", "O'Brien")
                .sql();
        assertEquals("SELECT * FROM users WHERE name = 'O''Brien'", sql);
    }

    @Test
    void where_multipleConditions_joinedWithAnd() {
        String sql = DynamicQuery.table("users")
                .where("active", true)
                .where("age", ">", 18)
                .sql();
        assertEquals("SELECT * FROM users WHERE active = TRUE AND age > 18", sql);
    }

    @Test
    void orWhere_usesOrConnector() {
        String sql = DynamicQuery.table("users")
                .where("role", "admin")
                .orWhere("role", "superuser")
                .sql();
        assertEquals("SELECT * FROM users WHERE role = 'admin' OR role = 'superuser'", sql);
    }

    @Test
    void whereIn_formatsCorrectly() {
        String sql = DynamicQuery.table("users")
                .whereIn("id", List.of(1, 2, 3))
                .sql();
        assertEquals("SELECT * FROM users WHERE id IN (1, 2, 3)", sql);
    }

    @Test
    void whereNotIn_formatsCorrectly() {
        String sql = DynamicQuery.table("users")
                .whereNotIn("status", List.of("banned", "pending"))
                .sql();
        assertEquals("SELECT * FROM users WHERE status NOT IN ('banned', 'pending')", sql);
    }

    @Test
    void whereNull_formatsCorrectly() {
        String sql = DynamicQuery.table("users")
                .whereNull("deleted_at")
                .sql();
        assertEquals("SELECT * FROM users WHERE deleted_at IS NULL", sql);
    }

    @Test
    void whereNotNull_formatsCorrectly() {
        String sql = DynamicQuery.table("users")
                .whereNotNull("email_verified_at")
                .sql();
        assertEquals("SELECT * FROM users WHERE email_verified_at IS NOT NULL", sql);
    }

    @Test
    void whereRaw_embedsLiteralSql() {
        String sql = DynamicQuery.table("users")
                .whereRaw("age BETWEEN 18 AND 65")
                .sql();
        assertEquals("SELECT * FROM users WHERE age BETWEEN 18 AND 65", sql);
    }

    @Test
    void orWhereRaw_usesOrConnector() {
        String sql = DynamicQuery.table("users")
                .where("role", "admin")
                .orWhereRaw("super_user = TRUE")
                .sql();
        assertEquals("SELECT * FROM users WHERE role = 'admin' OR super_user = TRUE", sql);
    }

    // -------------------------------------------------------------------------
    // JOINs
    // -------------------------------------------------------------------------

    @Test
    void join_innerJoin() {
        String sql = DynamicQuery.table("users")
                .select("users.id", "orders.total")
                .join("orders", "users.id", "=", "orders.user_id")
                .sql();
        assertEquals(
                "SELECT users.id, orders.total FROM users INNER JOIN orders ON users.id = orders.user_id",
                sql);
    }

    @Test
    void leftJoin() {
        String sql = DynamicQuery.table("users")
                .leftJoin("profiles", "users.id", "=", "profiles.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users LEFT JOIN profiles ON users.id = profiles.user_id",
                sql);
    }

    @Test
    void rightJoin() {
        String sql = DynamicQuery.table("orders")
                .rightJoin("users", "orders.user_id", "=", "users.id")
                .sql();
        assertEquals(
                "SELECT * FROM orders RIGHT JOIN users ON orders.user_id = users.id",
                sql);
    }

    @Test
    void crossJoin() {
        String sql = DynamicQuery.table("products")
                .crossJoin("categories")
                .sql();
        assertEquals("SELECT * FROM products CROSS JOIN categories", sql);
    }

    // -------------------------------------------------------------------------
    // GROUP BY / HAVING
    // -------------------------------------------------------------------------

    @Test
    void groupBy_singleColumn() {
        String sql = DynamicQuery.table("orders")
                .select("user_id", "COUNT(*) as total")
                .groupBy("user_id")
                .sql();
        assertEquals("SELECT user_id, COUNT(*) as total FROM orders GROUP BY user_id", sql);
    }

    @Test
    void groupBy_multipleColumns() {
        String sql = DynamicQuery.table("sales")
                .groupBy("year", "month")
                .sql();
        assertEquals("SELECT * FROM sales GROUP BY year, month", sql);
    }

    @Test
    void having_basicCondition() {
        String sql = DynamicQuery.table("orders")
                .select("user_id", "COUNT(*) as cnt")
                .groupBy("user_id")
                .having("COUNT(*)", ">", 5)
                .sql();
        assertEquals(
                "SELECT user_id, COUNT(*) as cnt FROM orders GROUP BY user_id HAVING COUNT(*) > 5",
                sql);
    }

    @Test
    void havingRaw_embedsLiteralSql() {
        String sql = DynamicQuery.table("orders")
                .groupBy("user_id")
                .havingRaw("SUM(amount) > 1000")
                .sql();
        assertEquals("SELECT * FROM orders GROUP BY user_id HAVING SUM(amount) > 1000", sql);
    }

    // -------------------------------------------------------------------------
    // ORDER BY
    // -------------------------------------------------------------------------

    @Test
    void orderBy_defaultsToAsc() {
        String sql = DynamicQuery.table("users")
                .orderBy("name")
                .sql();
        assertEquals("SELECT * FROM users ORDER BY name ASC", sql);
    }

    @Test
    void orderByDesc() {
        String sql = DynamicQuery.table("users")
                .orderByDesc("created_at")
                .sql();
        assertEquals("SELECT * FROM users ORDER BY created_at DESC", sql);
    }

    @Test
    void orderBy_multipleColumns() {
        String sql = DynamicQuery.table("users")
                .orderBy("last_name")
                .orderBy("first_name", "ASC")
                .orderByDesc("created_at")
                .sql();
        assertEquals(
                "SELECT * FROM users ORDER BY last_name ASC, first_name ASC, created_at DESC",
                sql);
    }

    // -------------------------------------------------------------------------
    // LIMIT / OFFSET
    // -------------------------------------------------------------------------

    @Test
    void limit_appendsLimitClause() {
        String sql = DynamicQuery.table("users").limit(10).sql();
        assertEquals("SELECT * FROM users LIMIT 10", sql);
    }

    @Test
    void offset_appendsOffsetClause() {
        String sql = DynamicQuery.table("users").limit(10).offset(20).sql();
        assertEquals("SELECT * FROM users LIMIT 10 OFFSET 20", sql);
    }

    @Test
    void limit_negative_throws() {
        assertThrows(IllegalArgumentException.class,
                () -> DynamicQuery.table("users").limit(-1));
    }

    @Test
    void offsetOnly_generic_emitsBareOffset() {
        String sql = DynamicQuery.table("users").offset(20).sql();
        assertEquals("SELECT * FROM users OFFSET 20", sql);
    }

    // -------------------------------------------------------------------------
    // SQL dialects
    // -------------------------------------------------------------------------

    private static String page(SqlDialect dialect, Integer limit, Integer offset) {
        var b = DynamicQuery.table("users").orderBy("id").dialect(dialect);
        if (limit != null)  b.limit(limit);
        if (offset != null) b.offset(offset);
        return b.sql().substring("SELECT * FROM users ORDER BY id ASC".length());
    }

    @Test
    void dialect_limitOffsetFamily() {
        for (SqlDialect d : List.of(SqlDialect.GENERIC, SqlDialect.POSTGRESQL, SqlDialect.H2)) {
            assertEquals(" LIMIT 10 OFFSET 20", page(d, 10, 20), d.name());
            assertEquals(" LIMIT 10",           page(d, 10, null), d.name());
            assertEquals(" OFFSET 20",          page(d, null, 20), d.name());
        }
    }

    @Test
    void dialect_mysqlAndMariadb_offsetOnlyAddsMaxLimit() {
        for (SqlDialect d : List.of(SqlDialect.MYSQL, SqlDialect.MARIADB)) {
            assertEquals(" LIMIT 10 OFFSET 20", page(d, 10, 20), d.name());
            assertEquals(" LIMIT 10",           page(d, 10, null), d.name());
            assertEquals(" LIMIT 18446744073709551615 OFFSET 20", page(d, null, 20), d.name());
        }
    }

    @Test
    void dialect_sqlite_offsetOnlyAddsNegativeLimit() {
        assertEquals(" LIMIT 10 OFFSET 20", page(SqlDialect.SQLITE, 10, 20));
        assertEquals(" LIMIT 10",           page(SqlDialect.SQLITE, 10, null));
        assertEquals(" LIMIT -1 OFFSET 20", page(SqlDialect.SQLITE, null, 20));
    }

    @Test
    void dialect_standardAndOracle_useOffsetFetch() {
        for (SqlDialect d : List.of(SqlDialect.SQL_STANDARD, SqlDialect.ORACLE)) {
            assertEquals(" OFFSET 20 ROWS FETCH FIRST 10 ROWS ONLY", page(d, 10, 20), d.name());
            assertEquals(" FETCH FIRST 10 ROWS ONLY",                page(d, 10, null), d.name());
            assertEquals(" OFFSET 20 ROWS",                          page(d, null, 20), d.name());
        }
    }

    @Test
    void dialect_standard_doesNotRequireOrderBy() {
        String sql = DynamicQuery.table("users").dialect(SqlDialect.SQL_STANDARD).limit(5).sql();
        assertEquals("SELECT * FROM users FETCH FIRST 5 ROWS ONLY", sql);
    }

    @Test
    void dialect_sqlServer_limitOnlyAddsZeroOffset() {
        SqlDialect d = SqlDialect.SQL_SERVER;
        assertEquals(" OFFSET 20 ROWS FETCH FIRST 10 ROWS ONLY", page(d, 10, 20));
        assertEquals(" OFFSET 0 ROWS FETCH FIRST 10 ROWS ONLY",  page(d, 10, null));
        assertEquals(" OFFSET 20 ROWS",                          page(d, null, 20));
    }

    @Test
    void dialect_sqlServer_withoutOrderBy_throws() {
        var b = DynamicQuery.table("users").dialect(SqlDialect.SQL_SERVER).limit(10);
        assertThrows(IllegalStateException.class, b::sql);
        assertThrows(IllegalStateException.class, b::parameterizedSql);
    }

    @Test
    void dialect_sqlServer_withoutPagination_doesNotRequireOrderBy() {
        String sql = DynamicQuery.table("users").dialect(SqlDialect.SQL_SERVER).sql();
        assertEquals("SELECT * FROM users", sql);
    }

    @Test
    void dialect_appliesToParameterizedSql() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("active", true)
                .orderBy("id")
                .limit(10)
                .dialect(SqlDialect.ORACLE)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE active = ? ORDER BY id ASC FETCH FIRST 10 ROWS ONLY",
                pq.sql());
        assertEquals(List.of(true), pq.parameters());
    }

    @Test
    void dialect_null_throws() {
        assertThrows(NullPointerException.class,
                () -> DynamicQuery.table("users").dialect(null));
    }

    // -------------------------------------------------------------------------
    // Complex / integration-style queries
    // -------------------------------------------------------------------------

    @Test
    void complexQuery_allClauses() {
        String sql = DynamicQuery.from(User.class)
                .select("users.id", "users.first_name", "COUNT(orders.id) as order_count")
                .leftJoin("orders", "users.user_id", "=", "orders.user_id")
                .where("users.active", true)
                .whereNotNull("users.email_verified_at")
                .whereIn("users.role", List.of("customer", "vip"))
                .groupBy("users.id", "users.first_name")
                .having("COUNT(orders.id)", ">=", 1)
                .orderByDesc("order_count")
                .orderBy("users.first_name")
                .limit(25)
                .offset(50)
                .sql();

        assertEquals(
            "SELECT users.id, users.first_name, COUNT(orders.id) as order_count" +
            " FROM users" +
            " LEFT JOIN orders ON users.user_id = orders.user_id" +
            " WHERE users.active = TRUE" +
            " AND users.email_verified_at IS NOT NULL" +
            " AND users.role IN ('customer', 'vip')" +
            " GROUP BY users.id, users.first_name" +
            " HAVING COUNT(orders.id) >= 1" +
            " ORDER BY order_count DESC, users.first_name ASC" +
            " LIMIT 25" +
            " OFFSET 50",
            sql);
    }

    @Test
    void sql_isIdempotent() {
        var builder = DynamicQuery.table("users").where("id", 1).limit(5);
        assertEquals(builder.sql(), builder.sql());
    }

    // -------------------------------------------------------------------------
    // parameterizedSql()
    // -------------------------------------------------------------------------

    @Test
    void parameterizedSql_basicWhere_replacesValueWithPlaceholder() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("active", true)
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE active = ?", pq.sql());
        assertEquals(List.of(true), pq.parameters());
    }

    @Test
    void parameterizedSql_stringValue_notQuoted() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("name", "=", "O'Brien")
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE name = ?", pq.sql());
        assertEquals(List.of("O'Brien"), pq.parameters());
    }

    @Test
    void parameterizedSql_multipleWheres_parametersInOrder() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("active", true)
                .where("age", ">", 21)
                .where("name", "=", "Alice")
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE active = ? AND age > ? AND name = ?", pq.sql());
        assertEquals(List.of(true, 21, "Alice"), pq.parameters());
    }

    @Test
    void parameterizedSql_whereIn_expandsPlaceholders() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereIn("role", List.of("admin", "editor"))
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE role IN (?, ?)", pq.sql());
        assertEquals(List.of("admin", "editor"), pq.parameters());
    }

    @Test
    void parameterizedSql_whereNotIn_expandsPlaceholders() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereNotIn("status", List.of("banned", "pending"))
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE status NOT IN (?, ?)", pq.sql());
        assertEquals(List.of("banned", "pending"), pq.parameters());
    }

    @Test
    void parameterizedSql_whereNull_producesNoParameter() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereNull("deleted_at")
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE deleted_at IS NULL", pq.sql());
        assertTrue(pq.parameters().isEmpty());
    }

    @Test
    void parameterizedSql_whereNotNull_producesNoParameter() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereNotNull("email_verified_at")
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE email_verified_at IS NOT NULL", pq.sql());
        assertTrue(pq.parameters().isEmpty());
    }

    @Test
    void parameterizedSql_whereRaw_emittedAsIs_noParameter() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereRaw("age BETWEEN 18 AND 65")
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE age BETWEEN 18 AND 65", pq.sql());
        assertTrue(pq.parameters().isEmpty());
    }

    @Test
    void parameterizedSql_orWhere_preservesConnector() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("role", "admin")
                .orWhere("role", "superuser")
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE role = ? OR role = ?", pq.sql());
        assertEquals(List.of("admin", "superuser"), pq.parameters());
    }

    @Test
    void parameterizedSql_having_parameterized() {
        ParameterizedQuery pq = DynamicQuery.table("orders")
                .select("user_id", "COUNT(*) as cnt")
                .groupBy("user_id")
                .having("COUNT(*)", ">", 5)
                .parameterizedSql();

        assertEquals(
                "SELECT user_id, COUNT(*) as cnt FROM orders GROUP BY user_id HAVING COUNT(*) > ?",
                pq.sql());
        assertEquals(List.of(5), pq.parameters());
    }

    @Test
    void parameterizedSql_havingRaw_producesNoParameter() {
        ParameterizedQuery pq = DynamicQuery.table("orders")
                .groupBy("user_id")
                .havingRaw("SUM(amount) > 1000")
                .parameterizedSql();

        assertEquals("SELECT * FROM orders GROUP BY user_id HAVING SUM(amount) > 1000", pq.sql());
        assertTrue(pq.parameters().isEmpty());
    }

    @Test
    void parameterizedSql_limitOffset_remainLiteral() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("active", true)
                .limit(10)
                .offset(20)
                .parameterizedSql();

        assertEquals("SELECT * FROM users WHERE active = ? LIMIT 10 OFFSET 20", pq.sql());
        assertEquals(List.of(true), pq.parameters());
    }

    @Test
    void parameterizedSql_parametersListIsUnmodifiable() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("id", 1)
                .parameterizedSql();

        assertThrows(UnsupportedOperationException.class, () -> pq.parameters().add("hack"));
    }

    @Test
    void parameterizedSql_doesNotAffectSubsequentSelectCall() {
        var builder = DynamicQuery.table("users").where("active", true);
        ParameterizedQuery pq = builder.parameterizedSql();
        String inlineSql = builder.sql();

        assertEquals("SELECT * FROM users WHERE active = ?",    pq.sql());
        assertEquals("SELECT * FROM users WHERE active = TRUE", inlineSql);
    }

    @Test
    void parameterizedSql_complexSelectQuery() {
        ParameterizedQuery pq = DynamicQuery.from(User.class)
                .select("users.id", "users.first_name", "COUNT(orders.id) as order_count")
                .leftJoin("orders", "users.user_id", "=", "orders.user_id")
                .where("users.active", true)
                .whereNotNull("users.email_verified_at")
                .whereIn("users.role", List.of("customer", "vip"))
                .groupBy("users.id", "users.first_name")
                .having("COUNT(orders.id)", ">=", 1)
                .orderByDesc("order_count")
                .orderBy("users.first_name")
                .limit(25)
                .offset(50)
                .parameterizedSql();

        assertEquals(
            "SELECT users.id, users.first_name, COUNT(orders.id) as order_count" +
            " FROM users" +
            " LEFT JOIN orders ON users.user_id = orders.user_id" +
            " WHERE users.active = ?" +
            " AND users.email_verified_at IS NOT NULL" +
            " AND users.role IN (?, ?)" +
            " GROUP BY users.id, users.first_name" +
            " HAVING COUNT(orders.id) >= ?" +
            " ORDER BY order_count DESC, users.first_name ASC" +
            " LIMIT 25" +
            " OFFSET 50",
            pq.sql());
        assertEquals(List.of(true, "customer", "vip", 1), pq.parameters());
    }

    // =========================================================================
    // LIKE
    // =========================================================================

    @Test
    void whereLike_formatsCorrectly() {
        String sql = DynamicQuery.table("users")
                .whereLike("name", "J%")
                .sql();
        assertEquals("SELECT * FROM users WHERE name LIKE 'J%'", sql);
    }

    @Test
    void orWhereLike_formatsCorrectly() {
        String sql = DynamicQuery.table("users")
                .whereLike("name", "J%")
                .orWhereLike("email", "%@example.com")
                .sql();
        assertEquals("SELECT * FROM users WHERE name LIKE 'J%' OR email LIKE '%@example.com'", sql);
    }

    @Test
    void whereNotLike_formatsCorrectly() {
        String sql = DynamicQuery.table("users")
                .where("active", true)
                .whereNotLike("email", "%@spam.com")
                .orWhereNotLike("name", "test_%")
                .sql();
        assertEquals(
                "SELECT * FROM users WHERE active = TRUE AND email NOT LIKE '%@spam.com'" +
                " OR name NOT LIKE 'test_%'",
                sql);
    }

    @Test
    void whereLike_escapesQuotesInPattern() {
        String sql = DynamicQuery.table("users")
                .whereLike("name", "O'B%")
                .sql();
        assertEquals("SELECT * FROM users WHERE name LIKE 'O''B%'", sql);
    }

    @Test
    void parameterizedSql_whereLike_usesPlaceholders() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereLike("name", "J%")
                .orWhereNotLike("email", "%@spam.com")
                .parameterizedSql();
        assertEquals("SELECT * FROM users WHERE name LIKE ? OR email NOT LIKE ?", pq.sql());
        assertEquals(List.of("J%", "%@spam.com"), pq.parameters());
    }

    @Test
    void whereContains_wrapsAndEscapes() {
        String sql = DynamicQuery.table("products")
                .whereContains("code", "50%_off")
                .sql();
        assertEquals("SELECT * FROM products WHERE code LIKE '%50!%!_off%' ESCAPE '!'", sql);
    }

    @Test
    void whereStartsWith_and_whereEndsWith() {
        String sql = DynamicQuery.table("files")
                .whereStartsWith("path", "C:\\tmp")
                .orWhereEndsWith("name", "o'brien!.txt")
                .sql();
        assertEquals(
                "SELECT * FROM files WHERE path LIKE 'C:\\tmp%' ESCAPE '!'" +
                " OR name LIKE '%o''brien!!.txt' ESCAPE '!'",
                sql);
    }

    @Test
    void orWhereContains_and_orWhereStartsWith_and_whereEndsWith() {
        String sql = DynamicQuery.table("users")
                .whereEndsWith("email", "@example.com")
                .orWhereContains("name", "smith")
                .orWhereStartsWith("name", "Dr.")
                .sql();
        assertEquals(
                "SELECT * FROM users WHERE email LIKE '%@example.com' ESCAPE '!'" +
                " OR name LIKE '%smith%' ESCAPE '!'" +
                " OR name LIKE 'Dr.%' ESCAPE '!'",
                sql);
    }

    @Test
    void parameterizedSql_whereContains_escapesParameterOnly() {
        ParameterizedQuery pq = DynamicQuery.table("products")
                .whereContains("code", "50%")
                .whereStartsWith("sku", "A_")
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM products WHERE code LIKE ? ESCAPE '!' AND sku LIKE ? ESCAPE '!'",
                pq.sql());
        assertEquals(List.of("%50!%%", "A!_%"), pq.parameters());
    }

    @Test
    void update_withWhereLike() {
        ParameterizedQuery pq = DynamicQuery.update("users")
                .set("active", false)
                .whereLike("email", "%@spam.com")
                .parameterizedSql();
        assertEquals("UPDATE users SET active = ? WHERE email LIKE ?", pq.sql());
        assertEquals(List.of(false, "%@spam.com"), pq.parameters());
    }

    @Test
    void delete_withWhereContains() {
        String sql = DynamicQuery.delete("sessions")
                .whereContains("user_agent", "bot")
                .sql();
        assertEquals("DELETE FROM sessions WHERE user_agent LIKE '%bot%' ESCAPE '!'", sql);
    }

    @Test
    void escapeLike_escapesWildcardsAndEscapeChar() {
        assertEquals("50!%!_off!!x", SqlFormatter.escapeLike("50%_off!x"));
        assertEquals("plain", SqlFormatter.escapeLike("plain"));
    }

    @Test
    void escapeLike_leavesBackslashUnescaped() {
        assertEquals("C:\\tmp", SqlFormatter.escapeLike("C:\\tmp"));
    }

    // =========================================================================
    // INSERT
    // =========================================================================

    private static LinkedHashMap<String, Object> row(Object... pairs) {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }

    @Test
    void insert_singleRow_inlineSql() {
        String sql = DynamicQuery.insert("users",
                row("name", "Alice", "email", "alice@example.com", "active", true))
                .sql();
        assertEquals(
                "INSERT INTO users (name, email, active) VALUES ('Alice', 'alice@example.com', TRUE)",
                sql);
    }

    @Test
    void insert_singleRow_parameterizedSql() {
        ParameterizedQuery pq = DynamicQuery.insert("users",
                row("name", "Alice", "email", "alice@example.com", "active", true))
                .parameterizedSql();
        assertEquals("INSERT INTO users (name, email, active) VALUES (?, ?, ?)", pq.sql());
        assertEquals(List.of("Alice", "alice@example.com", true), pq.parameters());
    }

    @Test
    void insert_nullValue_rendersNullLiteral() {
        String sql = DynamicQuery.insert("users",
                row("name", "Alice", "deleted_at", null))
                .sql();
        assertEquals("INSERT INTO users (name, deleted_at) VALUES ('Alice', NULL)", sql);
    }

    @Test
    void insertBatch_multipleRows_inlineSql() {
        String sql = DynamicQuery.insertBatch("users", List.of(
                row("name", "Alice", "email", "alice@example.com"),
                row("name", "Bob",   "email", "bob@example.com")))
                .sql();
        assertEquals(
                "INSERT INTO users (name, email) VALUES ('Alice', 'alice@example.com'), ('Bob', 'bob@example.com')",
                sql);
    }

    @Test
    void insertBatch_multipleRows_parameterizedSql() {
        ParameterizedQuery pq = DynamicQuery.insertBatch("users", List.of(
                row("name", "Alice", "email", "alice@example.com"),
                row("name", "Bob",   "email", "bob@example.com")))
                .parameterizedSql();
        assertEquals("INSERT INTO users (name, email) VALUES (?, ?), (?, ?)", pq.sql());
        assertEquals(List.of("Alice", "alice@example.com", "Bob", "bob@example.com"), pq.parameters());
    }

    @Test
    void insert_fromModelClass_resolvesTable() {
        String sql = DynamicQuery.insert(User.class, row("first_name", "Alice"))
                .sql();
        assertTrue(sql.startsWith("INSERT INTO users"));
    }

    @Test
    void insert_noRows_throws() {
        assertThrows(IllegalArgumentException.class,
                () -> DynamicQuery.insertBatch("users", List.of()));
    }

    // =========================================================================
    // UPDATE
    // =========================================================================

    @Test
    void update_singleSet_noWhere() {
        String sql = DynamicQuery.update("users")
                .set("active", false)
                .sql();
        assertEquals("UPDATE users SET active = FALSE", sql);
    }

    @Test
    void update_multipleSet_withWhere() {
        String sql = DynamicQuery.update("users")
                .set("name", "Alice Updated")
                .set("active", true)
                .where("id", 42)
                .sql();
        assertEquals("UPDATE users SET name = 'Alice Updated', active = TRUE WHERE id = 42", sql);
    }

    @Test
    void update_parameterizedSql_setParamsBeforeWhereParams() {
        ParameterizedQuery pq = DynamicQuery.update("users")
                .set("name", "Alice")
                .set("active", false)
                .where("id", 42)
                .parameterizedSql();
        assertEquals("UPDATE users SET name = ?, active = ? WHERE id = ?", pq.sql());
        assertEquals(List.of("Alice", false, 42), pq.parameters());
    }

    @Test
    void update_withWhereIn() {
        String sql = DynamicQuery.update("users")
                .set("active", false)
                .whereIn("role", List.of("banned", "suspended"))
                .sql();
        assertEquals("UPDATE users SET active = FALSE WHERE role IN ('banned', 'suspended')", sql);
    }

    @Test
    void update_fromModelClass_resolvesTable() {
        String sql = DynamicQuery.update(User.class)
                .set("active", false)
                .sql();
        assertTrue(sql.startsWith("UPDATE users"));
    }

    @Test
    void update_noAssignments_throws() {
        assertThrows(IllegalStateException.class,
                () -> DynamicQuery.update("users").where("id", 1).sql());
    }

    @Test
    void update_parameterizedSql_whereInExpandsPlaceholders() {
        ParameterizedQuery pq = DynamicQuery.update("users")
                .set("active", false)
                .whereIn("id", List.of(1, 2, 3))
                .parameterizedSql();
        assertEquals("UPDATE users SET active = ? WHERE id IN (?, ?, ?)", pq.sql());
        assertEquals(List.of(false, 1, 2, 3), pq.parameters());
    }

    // =========================================================================
    // DELETE
    // =========================================================================

    @Test
    void delete_noWhere_fullTableDelete() {
        String sql = DynamicQuery.delete("sessions").sql();
        assertEquals("DELETE FROM sessions", sql);
    }

    @Test
    void delete_withWhere() {
        String sql = DynamicQuery.delete("users")
                .where("id", 42)
                .sql();
        assertEquals("DELETE FROM users WHERE id = 42", sql);
    }

    @Test
    void delete_multipleConditions() {
        String sql = DynamicQuery.delete("users")
                .where("active", false)
                .whereNull("email_verified_at")
                .sql();
        assertEquals("DELETE FROM users WHERE active = FALSE AND email_verified_at IS NULL", sql);
    }

    @Test
    void delete_parameterizedSql() {
        ParameterizedQuery pq = DynamicQuery.delete("users")
                .where("active", false)
                .whereIn("role", List.of("banned", "guest"))
                .parameterizedSql();
        assertEquals("DELETE FROM users WHERE active = ? AND role IN (?, ?)", pq.sql());
        assertEquals(List.of(false, "banned", "guest"), pq.parameters());
    }

    @Test
    void delete_noWhere_parameterizedSql_emptyParams() {
        ParameterizedQuery pq = DynamicQuery.delete("sessions").parameterizedSql();
        assertEquals("DELETE FROM sessions", pq.sql());
        assertTrue(pq.parameters().isEmpty());
    }

    @Test
    void delete_fromModelClass_resolvesTable() {
        String sql = DynamicQuery.delete(User.class).where("id", 1).sql();
        assertEquals("DELETE FROM users WHERE id = 1", sql);
    }

    // =========================================================================
    // @SoftDeleted — primary table
    // =========================================================================

    @Test
    void softDelete_default_addsIsNullFilter() {
        String sql = DynamicQuery.from(SoftUser.class).sql();
        assertEquals("SELECT * FROM users WHERE users.deleted_at IS NULL", sql);
    }

    @Test
    void softDelete_customColumn_usesAnnotatedName() {
        String sql = DynamicQuery.from(SoftOrder.class).sql();
        assertEquals("SELECT * FROM orders WHERE orders.removed_at IS NULL", sql);
    }

    @Test
    void softDelete_noAnnotation_noFilter() {
        // User has @Model but NOT @SoftDeleted — existing behaviour unchanged
        String sql = DynamicQuery.from(User.class).sql();
        assertEquals("SELECT * FROM users", sql);
    }

    @Test
    void softDelete_default_prependsBeforeUserWhere() {
        String sql = DynamicQuery.from(SoftUser.class)
                .where("active", true)
                .where("age", ">", 18)
                .sql();
        assertEquals(
                "SELECT * FROM users WHERE users.deleted_at IS NULL AND active = TRUE AND age > 18",
                sql);
    }

    @Test
    void withDeleted_suppressesFilter() {
        String sql = DynamicQuery.from(SoftUser.class)
                .withDeleted()
                .sql();
        assertEquals("SELECT * FROM users", sql);
    }

    @Test
    void withDeleted_withUserWhere_onlyShowsUserWhere() {
        String sql = DynamicQuery.from(SoftUser.class)
                .withDeleted()
                .where("active", true)
                .sql();
        assertEquals("SELECT * FROM users WHERE active = TRUE", sql);
    }

    @Test
    void onlyDeleted_addsIsNotNullFilter() {
        String sql = DynamicQuery.from(SoftUser.class)
                .onlyDeleted()
                .sql();
        assertEquals("SELECT * FROM users WHERE users.deleted_at IS NOT NULL", sql);
    }

    @Test
    void onlyDeleted_withUserWhere() {
        String sql = DynamicQuery.from(SoftUser.class)
                .onlyDeleted()
                .where("active", false)
                .sql();
        assertEquals(
                "SELECT * FROM users WHERE users.deleted_at IS NOT NULL AND active = FALSE",
                sql);
    }

    @Test
    void softDelete_table_entryPoint_noFilter() {
        // DynamicQuery.table() has no model class → no automatic soft-delete filter
        String sql = DynamicQuery.table("users").sql();
        assertEquals("SELECT * FROM users", sql);
    }

    // =========================================================================
    // @SoftDeleted — JOIN targets
    // =========================================================================

    @Test
    void softDelete_joinWithModelClass_addsOnCondition() {
        String sql = DynamicQuery.from(SoftUser.class)
                .join(SoftOrder.class, "users.id", "=", "orders.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users" +
                " INNER JOIN orders ON users.id = orders.user_id AND orders.removed_at IS NULL" +
                " WHERE users.deleted_at IS NULL",
                sql);
    }

    @Test
    void softDelete_leftJoinWithModelClass_addsOnCondition() {
        String sql = DynamicQuery.from(SoftUser.class)
                .leftJoin(SoftOrder.class, "users.id", "=", "orders.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users" +
                " LEFT JOIN orders ON users.id = orders.user_id AND orders.removed_at IS NULL" +
                " WHERE users.deleted_at IS NULL",
                sql);
    }

    @Test
    void softDelete_joinNonSoftDeletedModel_noOnCondition() {
        // Product has no @SoftDeleted → join ON has no extra condition
        String sql = DynamicQuery.from(SoftUser.class)
                .join(Product.class, "users.id", "=", "products.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users" +
                " INNER JOIN products ON users.id = products.user_id" +
                " WHERE users.deleted_at IS NULL",
                sql);
    }

    @Test
    void withDeleted_suppressesJoinOnConditionToo() {
        String sql = DynamicQuery.from(SoftUser.class)
                .withDeleted()
                .join(SoftOrder.class, "users.id", "=", "orders.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users" +
                " INNER JOIN orders ON users.id = orders.user_id",
                sql);
    }

    @Test
    void onlyDeleted_joinStillUsesIsNull() {
        // onlyDeleted() flips primary to IS NOT NULL but JOIN target keeps IS NULL
        String sql = DynamicQuery.from(SoftUser.class)
                .onlyDeleted()
                .join(SoftOrder.class, "users.id", "=", "orders.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users" +
                " INNER JOIN orders ON users.id = orders.user_id AND orders.removed_at IS NULL" +
                " WHERE users.deleted_at IS NOT NULL",
                sql);
    }

    @Test
    void softDelete_stringJoin_noOnCondition() {
        // String-based join overload is not soft-delete-aware
        String sql = DynamicQuery.from(SoftUser.class)
                .join("orders", "users.id", "=", "orders.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users" +
                " INNER JOIN orders ON users.id = orders.user_id" +
                " WHERE users.deleted_at IS NULL",
                sql);
    }

    @Test
    void softDelete_nonSoftDeletedPrimary_softDeletedJoin() {
        // Primary has no @SoftDeleted; joined table does
        String sql = DynamicQuery.from(User.class)
                .join(SoftOrder.class, "users.user_id", "=", "orders.user_id")
                .sql();
        assertEquals(
                "SELECT * FROM users" +
                " INNER JOIN orders ON users.user_id = orders.user_id AND orders.removed_at IS NULL",
                sql);
    }

    // =========================================================================
    // @SoftDeleted — parameterized SQL
    // =========================================================================

    @Test
    void softDelete_parameterizedSql_noExtraParameters() {
        // IS NULL / IS NOT NULL carry no bind values
        ParameterizedQuery pq = DynamicQuery.from(SoftUser.class)
                .where("active", true)
                .parameterizedSql();
        assertEquals("SELECT * FROM users WHERE users.deleted_at IS NULL AND active = ?", pq.sql());
        assertEquals(List.of(true), pq.parameters());
    }

    @Test
    void softDelete_onlyDeleted_parameterizedSql_noExtraParameters() {
        ParameterizedQuery pq = DynamicQuery.from(SoftUser.class)
                .onlyDeleted()
                .where("role", "admin")
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE users.deleted_at IS NOT NULL AND role = ?",
                pq.sql());
        assertEquals(List.of("admin"), pq.parameters());
    }

    @Test
    void softDelete_joinOnCondition_parameterizedSql_noExtraParameters() {
        ParameterizedQuery pq = DynamicQuery.from(SoftUser.class)
                .join(SoftOrder.class, "users.id", "=", "orders.user_id")
                .where("users.active", true)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users" +
                " INNER JOIN orders ON users.id = orders.user_id AND orders.removed_at IS NULL" +
                " WHERE users.deleted_at IS NULL AND users.active = ?",
                pq.sql());
        assertEquals(List.of(true), pq.parameters());
    }

    // =========================================================================
    // Subqueries — whereIn / whereNotIn with a QueryBuilder
    // =========================================================================

    @Test
    void whereInSubquery_inlineSql() {
        QueryBuilder admins = DynamicQuery.table("roles")
                .select("user_id")
                .where("name", "admin");
        String sql = DynamicQuery.table("users")
                .whereIn("id", admins)
                .sql();
        assertEquals(
                "SELECT * FROM users WHERE id IN (SELECT user_id FROM roles WHERE name = 'admin')",
                sql);
    }

    @Test
    void whereInSubquery_parametersInterleavedInPlaceholderOrder() {
        QueryBuilder sub = DynamicQuery.table("orders")
                .select("user_id")
                .where("status", "paid")
                .where("total", ">", 100);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("active", true)
                .whereIn("id", sub)
                .where("country", "NZ")
                .having("COUNT(*)", ">", 2)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE active = ?" +
                " AND id IN (SELECT user_id FROM orders WHERE status = ? AND total > ?)" +
                " AND country = ? HAVING COUNT(*) > ?",
                pq.sql());
        assertEquals(List.of(true, "paid", 100, "NZ", 2), pq.parameters());
    }

    @Test
    void whereInSubquery_subqueryHavingParametersStayInsideSubquery() {
        QueryBuilder sub = DynamicQuery.table("orders")
                .select("user_id")
                .where("status", "paid")
                .groupBy("user_id")
                .having("COUNT(*)", ">=", 3);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereIn("id", sub)
                .where("active", true)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE id IN" +
                " (SELECT user_id FROM orders WHERE status = ? GROUP BY user_id HAVING COUNT(*) >= ?)" +
                " AND active = ?",
                pq.sql());
        assertEquals(List.of("paid", 3, true), pq.parameters());
    }

    @Test
    void whereInSubquery_nestedSubqueries() {
        QueryBuilder inner = DynamicQuery.table("regions")
                .select("id")
                .where("code", "APAC");
        QueryBuilder middle = DynamicQuery.table("stores")
                .select("id")
                .where("open", true)
                .whereIn("region_id", inner);
        ParameterizedQuery pq = DynamicQuery.table("orders")
                .whereIn("store_id", middle)
                .where("total", ">", 50)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM orders WHERE store_id IN (SELECT id FROM stores WHERE open = ?" +
                " AND region_id IN (SELECT id FROM regions WHERE code = ?)) AND total > ?",
                pq.sql());
        assertEquals(List.of(true, "APAC", 50), pq.parameters());
    }

    @Test
    void whereNotInAndOrVariants_subquery() {
        QueryBuilder banned = DynamicQuery.table("bans").select("user_id").where("active", true);
        QueryBuilder vips   = DynamicQuery.table("vips").select("user_id").where("tier", 1);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereNotIn("id", banned)
                .orWhereIn("id", vips)
                .orWhereNotIn("id", banned)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE id NOT IN (SELECT user_id FROM bans WHERE active = ?)" +
                " OR id IN (SELECT user_id FROM vips WHERE tier = ?)" +
                " OR id NOT IN (SELECT user_id FROM bans WHERE active = ?)",
                pq.sql());
        assertEquals(List.of(true, 1, true), pq.parameters());
    }

    @Test
    void whereInSubquery_softDeletedSubqueryAndPagination() {
        QueryBuilder sub = DynamicQuery.from(SoftOrder.class)
                .select("user_id")
                .where("total", ">", 10)
                .orderBy("total")
                .limit(5);
        ParameterizedQuery pq = DynamicQuery.from(SoftUser.class)
                .whereIn("id", sub)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE users.deleted_at IS NULL AND id IN" +
                " (SELECT user_id FROM orders WHERE orders.removed_at IS NULL AND total > ?" +
                " ORDER BY total ASC LIMIT 5)",
                pq.sql());
        assertEquals(List.of(10), pq.parameters());
    }

    @Test
    void whereInSubquery_inUpdateAndDelete_parametersAfterSetValues() {
        QueryBuilder sub = DynamicQuery.table("bans").select("user_id").where("reason", "spam");

        ParameterizedQuery update = DynamicQuery.update("users")
                .set("active", false)
                .whereIn("id", sub)
                .parameterizedSql();
        assertEquals(
                "UPDATE users SET active = ? WHERE id IN (SELECT user_id FROM bans WHERE reason = ?)",
                update.sql());
        assertEquals(List.of(false, "spam"), update.parameters());

        ParameterizedQuery delete = DynamicQuery.delete("users")
                .whereIn("id", sub)
                .parameterizedSql();
        assertEquals(
                "DELETE FROM users WHERE id IN (SELECT user_id FROM bans WHERE reason = ?)",
                delete.sql());
        assertEquals(List.of("spam"), delete.parameters());
    }

    @Test
    void whereInSubquery_reflectsLaterChangesToSubquery() {
        QueryBuilder sub = DynamicQuery.table("roles").select("user_id");
        QueryBuilder outer = DynamicQuery.table("users").whereIn("id", sub);
        sub.where("name", "admin");
        ParameterizedQuery pq = outer.parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE id IN (SELECT user_id FROM roles WHERE name = ?)",
                pq.sql());
        assertEquals(List.of("admin"), pq.parameters());
    }

    @Test
    void whereInSubquery_nullSubquery_throws() {
        assertThrows(NullPointerException.class,
                () -> DynamicQuery.table("users").whereIn("id", (QueryBuilder) null));
    }

    @Test
    void whereInSubquery_selfReference_throws() {
        QueryBuilder q = DynamicQuery.table("users");
        assertThrows(IllegalArgumentException.class, () -> q.whereIn("id", q));
    }

    @Test
    void whereInSubquery_indirectCycle_throws() {
        QueryBuilder a = DynamicQuery.table("a");
        QueryBuilder b = DynamicQuery.table("b");
        QueryBuilder c = DynamicQuery.table("c");
        a.whereIn("id", b);
        b.whereIn("id", c);
        assertThrows(IllegalArgumentException.class, () -> c.whereNotIn("id", a));
    }

    // =========================================================================
    // Subqueries — whereExists / whereNotExists
    // =========================================================================

    @Test
    void whereExists_inlineSql() {
        QueryBuilder orders = DynamicQuery.table("orders")
                .select("1")
                .whereRaw("orders.user_id = users.id")
                .where("orders.status", "paid");
        String sql = DynamicQuery.table("users")
                .whereExists(orders)
                .sql();
        assertEquals(
                "SELECT * FROM users WHERE EXISTS" +
                " (SELECT 1 FROM orders WHERE orders.user_id = users.id AND orders.status = 'paid')",
                sql);
    }

    @Test
    void whereExists_parametersInterleavedInPlaceholderOrder() {
        QueryBuilder orders = DynamicQuery.table("orders")
                .select("1")
                .whereRaw("orders.user_id = users.id")
                .where("orders.status", "paid")
                .where("orders.total", ">", 100);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("active", true)
                .whereExists(orders)
                .where("country", "NZ")
                .groupBy("country")
                .having("COUNT(*)", ">", 2)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE active = ? AND EXISTS" +
                " (SELECT 1 FROM orders WHERE orders.user_id = users.id" +
                " AND orders.status = ? AND orders.total > ?)" +
                " AND country = ? GROUP BY country HAVING COUNT(*) > ?",
                pq.sql());
        assertEquals(List.of(true, "paid", 100, "NZ", 2), pq.parameters());
    }

    @Test
    void whereNotExistsAndOrVariants() {
        QueryBuilder bans = DynamicQuery.table("bans").select("1")
                .whereRaw("bans.user_id = users.id").where("bans.active", true);
        QueryBuilder vips = DynamicQuery.table("vips").select("1")
                .whereRaw("vips.user_id = users.id").where("vips.tier", 1);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereNotExists(bans)
                .orWhereExists(vips)
                .orWhereNotExists(bans)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users" +
                " WHERE NOT EXISTS (SELECT 1 FROM bans WHERE bans.user_id = users.id AND bans.active = ?)" +
                " OR EXISTS (SELECT 1 FROM vips WHERE vips.user_id = users.id AND vips.tier = ?)" +
                " OR NOT EXISTS (SELECT 1 FROM bans WHERE bans.user_id = users.id AND bans.active = ?)",
                pq.sql());
        assertEquals(List.of(true, 1, true), pq.parameters());
    }

    @Test
    void whereExists_containingWhereInSubquery_nestedParameterOrder() {
        QueryBuilder paidStatuses = DynamicQuery.table("statuses")
                .select("id")
                .where("paid", true);
        QueryBuilder orders = DynamicQuery.table("orders")
                .select("1")
                .whereRaw("orders.user_id = users.id")
                .whereIn("orders.status_id", paidStatuses)
                .where("orders.total", ">", 50);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("country", "NZ")
                .whereExists(orders)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE country = ? AND EXISTS" +
                " (SELECT 1 FROM orders WHERE orders.user_id = users.id" +
                " AND orders.status_id IN (SELECT id FROM statuses WHERE paid = ?)" +
                " AND orders.total > ?)",
                pq.sql());
        assertEquals(List.of("NZ", true, 50), pq.parameters());
    }

    @Test
    void whereExists_inUpdateAndDelete_parametersAfterSetValues() {
        QueryBuilder bans = DynamicQuery.table("bans").select("1")
                .whereRaw("bans.user_id = users.id").where("bans.reason", "spam");

        ParameterizedQuery update = DynamicQuery.update("users")
                .set("active", false)
                .whereExists(bans)
                .parameterizedSql();
        assertEquals(
                "UPDATE users SET active = ? WHERE EXISTS" +
                " (SELECT 1 FROM bans WHERE bans.user_id = users.id AND bans.reason = ?)",
                update.sql());
        assertEquals(List.of(false, "spam"), update.parameters());

        ParameterizedQuery delete = DynamicQuery.delete("users")
                .whereNotExists(bans)
                .parameterizedSql();
        assertEquals(
                "DELETE FROM users WHERE NOT EXISTS" +
                " (SELECT 1 FROM bans WHERE bans.user_id = users.id AND bans.reason = ?)",
                delete.sql());
        assertEquals(List.of("spam"), delete.parameters());
    }

    @Test
    void whereExists_softDeletedSubqueryAndOuter() {
        QueryBuilder orders = DynamicQuery.from(SoftOrder.class)
                .select("1")
                .whereRaw("orders.user_id = users.id");
        ParameterizedQuery pq = DynamicQuery.from(SoftUser.class)
                .whereExists(orders)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE users.deleted_at IS NULL AND EXISTS" +
                " (SELECT 1 FROM orders WHERE orders.removed_at IS NULL" +
                " AND orders.user_id = users.id)",
                pq.sql());
        assertEquals(List.of(), pq.parameters());
    }

    @Test
    void whereExists_nullSubquery_throws() {
        assertThrows(NullPointerException.class,
                () -> DynamicQuery.table("users").whereExists(null));
    }

    @Test
    void whereExists_selfReferenceAndCycle_throw() {
        QueryBuilder a = DynamicQuery.table("a");
        assertThrows(IllegalArgumentException.class, () -> a.whereExists(a));

        QueryBuilder b = DynamicQuery.table("b");
        a.whereExists(b);
        // Cycle detection spans both kinds: b -> a via whereIn, a -> b via whereExists
        assertThrows(IllegalArgumentException.class, () -> b.whereIn("id", a));
        assertThrows(IllegalArgumentException.class, () -> b.whereNotExists(a));
    }

    // =========================================================================
    // Subqueries — parameter-order boundary cases (all values distinct so any
    // misordering is detectable)
    // =========================================================================

    private static void assertPlaceholderCountMatches(ParameterizedQuery pq) {
        long placeholders = pq.sql().chars().filter(c -> c == '?').count();
        assertEquals(placeholders, pq.parameters().size(),
                "placeholder count must equal parameter count");
    }

    @Test
    void whereExists_firstPredicate_followedByOuterParameters() {
        QueryBuilder orders = DynamicQuery.table("orders")
                .select("1")
                .whereRaw("orders.user_id = users.id")
                .where("orders.status", "paid")
                .where("orders.total", ">", 100);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereExists(orders)
                .where("country", "NZ")
                .where("age", ">", 21)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE EXISTS (SELECT 1 FROM orders WHERE orders.user_id = users.id" +
                " AND orders.status = ? AND orders.total > ?) AND country = ? AND age > ?",
                pq.sql());
        assertEquals(List.of("paid", 100, "NZ", 21), pq.parameters());
        assertPlaceholderCountMatches(pq);
    }

    @Test
    void whereNotIn_firstPredicate_followedByOuterParameters() {
        QueryBuilder bans = DynamicQuery.table("bans")
                .select("user_id")
                .where("reason", "spam")
                .where("active", true);
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereNotIn("id", bans)
                .whereIn("role", List.of("admin", "editor"))
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE id NOT IN (SELECT user_id FROM bans WHERE reason = ?" +
                " AND active = ?) AND role IN (?, ?)",
                pq.sql());
        assertEquals(List.of("spam", true, "admin", "editor"), pq.parameters());
        assertPlaceholderCountMatches(pq);
    }

    @Test
    void multipleSubqueries_separatedByOuterParameters_allDistinct() {
        QueryBuilder statuses = DynamicQuery.table("statuses")
                .select("id")
                .where("code", "S1");                         // p4 (nested)
        QueryBuilder orders = DynamicQuery.table("orders")
                .select("1")
                .whereRaw("orders.user_id = users.id")
                .where("orders.total", ">", 300)              // p3
                .whereIn("orders.status_id", statuses)        // p4
                .where("orders.channel", "web");              // p5
        QueryBuilder teams = DynamicQuery.table("teams")
                .select("user_id")
                .where("name", "T1")                          // p7
                .groupBy("user_id")
                .having("COUNT(*)", ">=", 8);                 // p8

        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("a", 1)                                // p1
                .where("b", 2)                                // p2
                .whereExists(orders)                          // p3–p5
                .where("c", 6)                                // p6
                .whereIn("id", teams)                         // p7–p8
                .whereIn("d", List.of(9, 10))                 // p9–p10
                .groupBy("d")
                .having("SUM(e)", ">", 11)                    // p11
                .parameterizedSql();

        assertEquals(
                "SELECT * FROM users WHERE a = ? AND b = ?" +
                " AND EXISTS (SELECT 1 FROM orders WHERE orders.user_id = users.id AND orders.total > ?" +
                " AND orders.status_id IN (SELECT id FROM statuses WHERE code = ?) AND orders.channel = ?)" +
                " AND c = ?" +
                " AND id IN (SELECT user_id FROM teams WHERE name = ? GROUP BY user_id HAVING COUNT(*) >= ?)" +
                " AND d IN (?, ?)" +
                " GROUP BY d HAVING SUM(e) > ?",
                pq.sql());
        assertEquals(List.of(1, 2, 300, "S1", "web", 6, "T1", 8, 9, 10, 11), pq.parameters());
        assertPlaceholderCountMatches(pq);
    }

    @Test
    void sameSubqueryUsedTwice_parametersEmittedAtEachPosition() {
        QueryBuilder bans = DynamicQuery.table("bans").select("user_id").where("reason", "spam");
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereNotIn("id", bans)
                .where("x", 1)
                .orWhereIn("id", bans)
                .where("y", 2)
                .parameterizedSql();
        assertEquals(
                "SELECT * FROM users WHERE id NOT IN (SELECT user_id FROM bans WHERE reason = ?)" +
                " AND x = ? OR id IN (SELECT user_id FROM bans WHERE reason = ?) AND y = ?",
                pq.sql());
        assertEquals(List.of("spam", 1, "spam", 2), pq.parameters());
        assertPlaceholderCountMatches(pq);
    }

    // -------------------------------------------------------------------------
    // whereColumn
    // -------------------------------------------------------------------------

    @Test
    void whereColumn_defaultsToEquals_andBindsNoParameter() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .whereColumn("first_name", "last_name")
                .parameterizedSql();
        assertEquals("SELECT * FROM users WHERE first_name = last_name", pq.sql());
        assertEquals(List.of(), pq.parameters());
    }

    @Test
    void whereColumn_withOperator_inlineAndParameterizedMatch() {
        QueryBuilder q = DynamicQuery.table("orders")
                .where("status", "paid")
                .whereColumn("updated_at", ">", "created_at")
                .orWhereColumn("paid_total", "<>", "total")
                .orWhereColumn("a", "b");
        assertEquals("SELECT * FROM orders WHERE status = 'paid' AND updated_at > created_at"
                + " OR paid_total <> total OR a = b", q.sql());
        ParameterizedQuery pq = q.parameterizedSql();
        assertEquals("SELECT * FROM orders WHERE status = ? AND updated_at > created_at"
                + " OR paid_total <> total OR a = b", pq.sql());
        assertEquals(List.of("paid"), pq.parameters());
        assertPlaceholderCountMatches(pq);
    }

    @Test
    void whereColumn_acceptsEveryComparisonOperator_andStripsWhitespace() {
        for (String op : List.of("=", "<>", "!=", "<", "<=", ">", ">=")) {
            assertEquals("SELECT * FROM t WHERE a " + op + " b",
                    DynamicQuery.table("t").whereColumn("a", " " + op + " ", "b").sql());
        }
    }

    @Test
    void whereColumn_acceptsQualifiedAndQuotedReferences() {
        String sql = DynamicQuery.table("t")
                .whereColumn("app.orders.user_id", "users.id")
                .whereColumn("\"order\".\"user id\"", "`users`.`id`")
                .whereColumn("[order].[user id]", "_t$1.col_2")
                .sql();
        assertEquals("SELECT * FROM t WHERE app.orders.user_id = users.id"
                + " AND \"order\".\"user id\" = `users`.`id`"
                + " AND [order].[user id] = _t$1.col_2", sql);
    }

    @Test
    void whereColumn_rejectsNonColumnReferences() {
        List<String> bad = List.of(
                "", " ", " id", "id ", "1id", "$id", "a b", "users.", ".id", "a..b", "*", "users.*",
                "id = 1", "id; DROP TABLE users", "id--", "id/*x*/", "LOWER(id)", "'id'", "a+b",
                "\"\"", "\"a\"b\"", "\"a", "`a`b`", "[a]b]", "[]", "\"a\0\"", "id\n");
        for (String col : bad) {
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("t").whereColumn(col, "b"), "left: " + col);
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("t").orWhereColumn("a", "=", col), "right: " + col);
        }
    }

    @Test
    void whereColumn_rejectsUnsupportedOperators() {
        for (String op : List.of("", "LIKE", "IN", "IS", "==", "=>", "= 1 OR 1 =", "<=>", "=;")) {
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("t").whereColumn("a", op, "b"), op);
        }
    }

    @Test
    void whereColumn_rejectsNulls() {
        assertThrows(NullPointerException.class, () -> DynamicQuery.table("t").whereColumn(null, "b"));
        assertThrows(NullPointerException.class, () -> DynamicQuery.table("t").whereColumn("a", null));
        assertThrows(NullPointerException.class,
                () -> DynamicQuery.table("t").whereColumn("a", null, "b"));
    }

    @Test
    void whereColumn_rejectedCallLeavesBuilderUnchanged() {
        QueryBuilder q = DynamicQuery.table("t").where("x", 1);
        assertThrows(IllegalArgumentException.class, () -> q.whereColumn("a", "b; --"));
        assertEquals("SELECT * FROM t WHERE x = 1", q.sql());
    }

    @Test
    void whereColumn_correlatesExistsSubquery_parameterOrderPreserved() {
        QueryBuilder paidOrders = DynamicQuery.table("orders")
                .select("1")
                .whereColumn("orders.user_id", "users.id")
                .where("orders.status", "paid");
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("active", true)
                .whereExists(paidOrders)
                .where("country", "NZ")
                .parameterizedSql();
        assertEquals("SELECT * FROM users WHERE active = ? AND EXISTS (SELECT 1 FROM orders"
                + " WHERE orders.user_id = users.id AND orders.status = ?) AND country = ?", pq.sql());
        assertEquals(List.of(true, "paid", "NZ"), pq.parameters());
        assertPlaceholderCountMatches(pq);
    }

    @Test
    void whereColumn_worksOnUpdateAndDelete() {
        ParameterizedQuery pq = DynamicQuery.update("accounts")
                .set("flagged", true)
                .whereColumn("balance", "<", "credit_limit")
                .parameterizedSql();
        assertEquals("UPDATE accounts SET flagged = ? WHERE balance < credit_limit", pq.sql());
        assertEquals(List.of(true), pq.parameters());

        assertEquals("DELETE FROM sessions WHERE expires_at <= last_seen",
                DynamicQuery.delete("sessions").whereColumn("expires_at", "<=", "last_seen").sql());
    }

    // -------------------------------------------------------------------------
    // Operator validation in where, having and joins
    // -------------------------------------------------------------------------

    @Test
    void where_acceptsAllowedOperators_normalizingKeywords() {
        ParameterizedQuery pq = DynamicQuery.table("users")
                .where("age", " >= ", 18)
                .where("name", "like", "a%")
                .orWhere("name", "not   Like", "b%")
                .where("email", "ILIKE", "%@x.com")
                .where("nick", "not ilike", "z%")
                .where("id", "!=", 0)
                .parameterizedSql();
        assertEquals("SELECT * FROM users WHERE age >= ? AND name LIKE ? OR name NOT LIKE ?"
                + " AND email ILIKE ? AND nick NOT ILIKE ? AND id != ?", pq.sql());
        assertEquals(List.of(18, "a%", "b%", "%@x.com", "z%", 0), pq.parameters());
    }

    @Test
    void where_rejectsUnsupportedOperators_leavingBuilderUnchanged() {
        QueryBuilder q = DynamicQuery.table("t").where("x", 1);
        for (String op : List.of("", "IN", "IS", "IS NOT", "==", "<=>", "= ? OR 1 =", "=;", "LIKE;",
                "NOTLIKE", "BETWEEN", "--")) {
            assertThrows(IllegalArgumentException.class, () -> q.where("a", op, 1), op);
            assertThrows(IllegalArgumentException.class, () -> q.orWhere("a", op, 1), op);
        }
        assertThrows(NullPointerException.class, () -> q.where("a", null, 1));
        assertEquals("SELECT * FROM t WHERE x = 1", q.sql());
    }

    @Test
    void whereAndHaving_columnExpressionsPassThroughUnchanged() {
        ParameterizedQuery pq = DynamicQuery.table("studies")
                .select("patient_id", "GROUP_CONCAT(DISTINCT modality ORDER BY modality SEPARATOR ',')")
                .where("LOWER(description)", "like", "%chest%")
                .whereIn("COALESCE(site_id, 0)", List.of(1, 2))
                .groupBy("patient_id")
                .having("GROUP_CONCAT(modality SEPARATOR ',')", "<>", "CT")
                .orHaving("COUNT(*) + SUM(series_count)", ">", 10)
                .parameterizedSql();
        assertEquals("SELECT patient_id, GROUP_CONCAT(DISTINCT modality ORDER BY modality SEPARATOR ',')"
                + " FROM studies WHERE LOWER(description) LIKE ? AND COALESCE(site_id, 0) IN (?, ?)"
                + " GROUP BY patient_id HAVING GROUP_CONCAT(modality SEPARATOR ',') <> ?"
                + " OR COUNT(*) + SUM(series_count) > ?", pq.sql());
        assertEquals(List.of("%chest%", 1, 2, "CT", 10), pq.parameters());
    }

    @Test
    void having_acceptsAllowedOperators_rejectsOthers() {
        assertEquals("SELECT * FROM t HAVING COUNT(*) >= 2 OR MAX(name) NOT LIKE 'a%'",
                DynamicQuery.table("t")
                        .having("COUNT(*)", ">=", 2)
                        .orHaving("MAX(name)", "not like", "a%")
                        .sql());
        for (String op : List.of("", "IN", "IS", "> 0 OR 1 >", "BETWEEN", ">;")) {
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("t").having("COUNT(*)", op, 1), op);
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("t").orHaving("COUNT(*)", op, 1), op);
        }
        assertThrows(NullPointerException.class,
                () -> DynamicQuery.table("t").having("COUNT(*)", null, 1));
        assertEquals("SELECT * FROM t HAVING COUNT(*) BETWEEN 1 AND 5",
                DynamicQuery.table("t").havingRaw("COUNT(*) BETWEEN 1 AND 5").sql());
    }

    @Test
    void join_acceptsComparisonOperators_andPassesNamesThrough() {
        assertEquals("SELECT * FROM users u INNER JOIN orders o ON u.id = o.user_id"
                        + " LEFT JOIN app.items i ON o.id <> i.order_id"
                        + " RIGHT JOIN refunds r ON o.total >= r.amount"
                        + " CROSS JOIN regions",
                DynamicQuery.table("users u")
                        .join("orders o", "u.id", " = ", "o.user_id")
                        .leftJoin("app.items i", "o.id", "<>", "i.order_id")
                        .rightJoin("refunds r", "o.total", ">=", "r.amount")
                        .crossJoin("regions")
                        .sql());
    }

    @Test
    void join_rejectsUnsupportedOperators() {
        for (String op : List.of("", "LIKE", "= o.uid OR 1", "==", "=;", "IN")) {
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("u").join("o", "u.id", op, "o.uid"), op);
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("u").leftJoin("o", "u.id", op, "o.uid"), op);
            assertThrows(IllegalArgumentException.class,
                    () -> DynamicQuery.table("u").rightJoin(SoftOrder.class, "u.id", op, "o.uid"), op);
        }
        assertThrows(NullPointerException.class,
                () -> DynamicQuery.table("u").join("o", "u.id", null, "o.uid"));
    }

    @Test
    void joinClause_crossJoinRejectsOperator() {
        assertThrows(IllegalArgumentException.class,
                () -> new com.dersoltech.dynamicquery.clauses.JoinClause(
                        com.dersoltech.dynamicquery.enums.JoinType.CROSS, "o", "u.id", "=", "o.uid"));
    }

    // =========================================================================
    // countSql() / parameterizedCountSql()
    // =========================================================================

    @Test
    void countSql_plainTable() {
        assertEquals("SELECT COUNT(*) AS aggregate FROM users",
                DynamicQuery.table("users").countSql());
    }

    @Test
    void countSql_replacesColumnsAndKeepsJoinsAndWhere() {
        String sql = DynamicQuery.table("users")
                .select("users.id", "orders.total")
                .join("orders", "users.id", "=", "orders.user_id")
                .where("active", true)
                .countSql();
        assertEquals(
                "SELECT COUNT(*) AS aggregate FROM users"
                        + " INNER JOIN orders ON users.id = orders.user_id WHERE active = TRUE",
                sql);
    }

    @Test
    void countSql_ignoresOrderByLimitAndOffset() {
        String sql = DynamicQuery.table("users")
                .where("active", true)
                .orderBy("name")
                .limit(25)
                .offset(50)
                .countSql();
        assertEquals("SELECT COUNT(*) AS aggregate FROM users WHERE active = TRUE", sql);
    }

    @Test
    void countSql_sqlServerPaginationWithoutOrderBy_doesNotThrow() {
        String sql = DynamicQuery.table("users")
                .dialect(SqlDialect.SQL_SERVER)
                .limit(10)
                .countSql();
        assertEquals("SELECT COUNT(*) AS aggregate FROM users", sql);
    }

    @Test
    void countSql_groupBy_wrapsQuery() {
        String sql = DynamicQuery.table("orders")
                .select("user_id")
                .groupBy("user_id")
                .orderBy("user_id")
                .limit(10)
                .countSql();
        assertEquals(
                "SELECT COUNT(*) AS aggregate FROM"
                        + " (SELECT user_id FROM orders GROUP BY user_id) aggregate_table",
                sql);
    }

    @Test
    void countSql_havingWithoutGroupBy_wrapsQuery() {
        String sql = DynamicQuery.table("orders")
                .select("SUM(amount) AS total")
                .havingRaw("SUM(amount) > 1000")
                .countSql();
        assertEquals(
                "SELECT COUNT(*) AS aggregate FROM"
                        + " (SELECT SUM(amount) AS total FROM orders HAVING SUM(amount) > 1000) aggregate_table",
                sql);
    }

    @Test
    void countSql_distinct_wrapsQuery() {
        String sql = DynamicQuery.table("users")
                .select("country")
                .distinct()
                .countSql();
        assertEquals(
                "SELECT COUNT(*) AS aggregate FROM (SELECT DISTINCT country FROM users) aggregate_table",
                sql);
    }

    @Test
    void countSql_softDelete_keepsFilterOnTableAndJoin() {
        String sql = DynamicQuery.from(SoftUser.class)
                .join(SoftOrder.class, "users.id", "=", "orders.user_id")
                .countSql();
        assertEquals(
                "SELECT COUNT(*) AS aggregate FROM users"
                        + " INNER JOIN orders ON users.id = orders.user_id AND orders.removed_at IS NULL"
                        + " WHERE users.deleted_at IS NULL",
                sql);
    }

    @Test
    void countSql_doesNotConsumeBuilder() {
        QueryBuilder qb = DynamicQuery.table("users").where("active", true).limit(5);
        String before = qb.sql();
        qb.countSql();
        assertEquals(before, qb.sql());
        assertEquals(qb.countSql(), qb.countSql());
    }

    @Test
    void parameterizedCountSql_plain_sameParametersAsSelect() {
        QueryBuilder qb = DynamicQuery.table("users")
                .where("active", true)
                .whereIn("role", List.of("admin", "editor"))
                .limit(10);
        ParameterizedQuery pq = qb.parameterizedCountSql();
        assertEquals("SELECT COUNT(*) AS aggregate FROM users WHERE active = ? AND role IN (?, ?)",
                pq.sql());
        assertEquals(qb.parameterizedSql().parameters(), pq.parameters());
    }

    @Test
    void parameterizedCountSql_wrapped_keepsWhereAndHavingParametersInOrder() {
        ParameterizedQuery pq = DynamicQuery.table("orders")
                .select("user_id")
                .where("status", "paid")
                .whereIn("user_id", DynamicQuery.table("users").select("id").where("active", true))
                .groupBy("user_id")
                .having("COUNT(*)", ">", 5)
                .parameterizedCountSql();
        assertEquals(
                "SELECT COUNT(*) AS aggregate FROM (SELECT user_id FROM orders"
                        + " WHERE status = ? AND user_id IN (SELECT id FROM users WHERE active = ?)"
                        + " GROUP BY user_id HAVING COUNT(*) > ?) aggregate_table",
                pq.sql());
        assertEquals(List.of("paid", true, 5), pq.parameters());
    }

    @Test
    void countSql_subqueryWithPagination_keepsSubqueryPagination() {
        // Only the outer query's ORDER BY / LIMIT are dropped.
        String sql = DynamicQuery.table("users")
                .whereIn("id", DynamicQuery.table("orders").select("user_id").orderBy("id").limit(3))
                .countSql();
        assertEquals(
                "SELECT COUNT(*) AS aggregate FROM users"
                        + " WHERE id IN (SELECT user_id FROM orders ORDER BY id ASC LIMIT 3)",
                sql);
    }
}

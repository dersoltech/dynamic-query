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
package com.dersoltech.dynamicquery.builder;

import com.dersoltech.dynamicquery.clauses.WhereClause;
import com.dersoltech.dynamicquery.enums.WhereType;
import com.dersoltech.dynamicquery.util.SqlFormatter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Base class for any builder that can carry a WHERE clause.
 *
 * <p>Subclasses receive the full WHERE fluent API and a protected
 * {@link #buildWhere(StringBuilder, List)} method.  The type parameter
 * {@code T} is the concrete subclass, enabling method chaining to return the
 * correct type throughout the hierarchy.
 *
 * @param <T> the concrete builder type
 */
public abstract class WhereCapableBuilder<T extends WhereCapableBuilder<T>> {

    /** The target table name. */
    protected final String           table;
    /** User-supplied WHERE predicates, in the order they were added. */
    protected final List<WhereClause> wheres = new ArrayList<>();

    /**
     * Creates a builder targeting the given table.
     *
     * @param table the target table name
     * @throws IllegalArgumentException if {@code table} is null or blank
     */
    protected WhereCapableBuilder(String table) {
        if (table == null || table.isBlank()) {
            throw new IllegalArgumentException("Table name must not be blank");
        }
        this.table = table;
    }

    /**
     * Returns this builder cast to its concrete type, for fluent chaining.
     *
     * @return this builder
     */
    @SuppressWarnings("unchecked")
    protected final T self() { return (T) this; }

    // =========================================================================
    // WHERE
    // =========================================================================

    /**
     * {@code AND column = value}
     *
     * @param column the column name
     * @param value the value to compare against
     * @return this builder
     */
    public T where(String column, Object value) {
        return where(column, "=", value);
    }

    /**
     * {@code AND column operator value}
     *
     * <p>The value is bound as a parameter and the column is written into
     * the SQL as given. The operator is validated: it must be one of
     * {@code = <> != < <= > >=}, {@code LIKE}, {@code NOT LIKE},
     * {@code ILIKE} or {@code NOT ILIKE}. Keywords are case-insensitive and
     * upper-cased in the output. For any other operator, use
     * {@link #whereRaw(String)}.
     *
     * @param column the column name or expression
     * @param operator the comparison operator, e.g. {@code >}
     * @param value the value to compare against
     * @return this builder
     * @throws NullPointerException     if {@code operator} is null
     * @throws IllegalArgumentException if {@code operator} is not allowed
     */
    public T where(String column, String operator, Object value) {
        wheres.add(WhereClause.basic(WhereType.AND, column, operator, value));
        return self();
    }

    /**
     * {@code OR column = value}
     *
     * @param column the column name
     * @param value the value to compare against
     * @return this builder
     */
    public T orWhere(String column, Object value) {
        return orWhere(column, "=", value);
    }

    /**
     * {@code OR column operator value}
     *
     * @param column the column name
     * @param operator the comparison operator, e.g. {@code >}
     * @param value the value to compare against
     * @return this builder
     * @throws NullPointerException     if {@code operator} is null
     * @throws IllegalArgumentException if {@code operator} is not allowed
     * @see #where(String, String, Object)
     */
    public T orWhere(String column, String operator, Object value) {
        wheres.add(WhereClause.basic(WhereType.OR, column, operator, value));
        return self();
    }

    /**
     * {@code AND column = otherColumn} — compares two columns; no parameter is bound.
     *
     * @param column      the left-hand column reference
     * @param otherColumn the right-hand column reference
     * @return this builder
     * @throws NullPointerException     if either column is null
     * @throws IllegalArgumentException if either column is not a column reference
     * @see #whereColumn(String, String, String)
     */
    public T whereColumn(String column, String otherColumn) {
        return whereColumn(column, "=", otherColumn);
    }

    /**
     * {@code AND column operator otherColumn} — compares two columns; no
     * parameter is bound.
     *
     * <p>Unlike {@link #where(String, String, Object)}, whose value is bound
     * as a parameter, both columns are written into the SQL. To keep that
     * safe, each must be a plain column reference, optionally qualified and
     * optionally quoted ({@code id}, {@code users.id}, {@code "order".id}),
     * and the operator must be one of {@code = <> != < <= > >=}; anything
     * else throws {@code IllegalArgumentException}. Validation does not make
     * untrusted input safe to use as a column name, as it could still name
     * any column; allow-list such input first.
     *
     * <p>The main use is correlating a subquery with its outer query:
     *
     * <pre>{@code
     * QueryBuilder paidOrders = DynamicQuery.table("orders")
     *         .select("1")
     *         .whereColumn("orders.user_id", "users.id")
     *         .where("orders.status", "paid");
     *
     * DynamicQuery.table("users").whereExists(paidOrders).parameterizedSql();
     * // SELECT * FROM users WHERE EXISTS
     * //   (SELECT 1 FROM orders WHERE orders.user_id = users.id AND orders.status = ?)
     * // ["paid"]
     * }</pre>
     *
     * @param column      the left-hand column reference
     * @param operator    one of {@code = <> != < <= > >=}; surrounding whitespace is ignored
     * @param otherColumn the right-hand column reference
     * @return this builder
     * @throws NullPointerException     if any argument is null
     * @throws IllegalArgumentException if a column is not a column reference or
     *                                  the operator is not an allowed comparison
     */
    public T whereColumn(String column, String operator, String otherColumn) {
        wheres.add(WhereClause.column(WhereType.AND, column, operator, otherColumn));
        return self();
    }

    /**
     * {@code OR column = otherColumn} — compares two columns; no parameter is bound.
     *
     * @param column      the left-hand column reference
     * @param otherColumn the right-hand column reference
     * @return this builder
     * @throws NullPointerException     if either column is null
     * @throws IllegalArgumentException if either column is not a column reference
     * @see #whereColumn(String, String, String)
     */
    public T orWhereColumn(String column, String otherColumn) {
        return orWhereColumn(column, "=", otherColumn);
    }

    /**
     * {@code OR column operator otherColumn} — compares two columns; no parameter is bound.
     *
     * @param column      the left-hand column reference
     * @param operator    one of {@code = <> != < <= > >=}; surrounding whitespace is ignored
     * @param otherColumn the right-hand column reference
     * @return this builder
     * @throws NullPointerException     if any argument is null
     * @throws IllegalArgumentException if a column is not a column reference or
     *                                  the operator is not an allowed comparison
     * @see #whereColumn(String, String, String)
     */
    public T orWhereColumn(String column, String operator, String otherColumn) {
        wheres.add(WhereClause.column(WhereType.OR, column, operator, otherColumn));
        return self();
    }

    /**
     * {@code AND column IN (values)}
     *
     * @param column the column name
     * @param values the values to match
     * @return this builder
     */
    public T whereIn(String column, Collection<?> values) {
        wheres.add(WhereClause.in(WhereType.AND, column, toObjectList(values)));
        return self();
    }

    /**
     * {@code OR column IN (values)}
     *
     * @param column the column name
     * @param values the values to match
     * @return this builder
     */
    public T orWhereIn(String column, Collection<?> values) {
        wheres.add(WhereClause.in(WhereType.OR, column, toObjectList(values)));
        return self();
    }

    /**
     * {@code AND column NOT IN (values)}
     *
     * @param column the column name
     * @param values the values to exclude
     * @return this builder
     */
    public T whereNotIn(String column, Collection<?> values) {
        wheres.add(WhereClause.notIn(WhereType.AND, column, toObjectList(values)));
        return self();
    }

    /**
     * {@code OR column NOT IN (values)}
     *
     * @param column the column name
     * @param values the values to exclude
     * @return this builder
     */
    public T orWhereNotIn(String column, Collection<?> values) {
        wheres.add(WhereClause.notIn(WhereType.OR, column, toObjectList(values)));
        return self();
    }

    /**
     * {@code AND column IN (SELECT ...)}
     *
     * <p>The subquery is held by reference and rendered each time this builder
     * produces SQL. With {@code parameterizedSql()}, the subquery's parameters
     * are inserted into this builder's parameter list at the subquery's
     * position, so placeholder order is preserved.
     *
     * <pre>{@code
     * QueryBuilder admins = DynamicQuery.table("roles")
     *         .select("user_id")
     *         .where("name", "admin");
     *
     * DynamicQuery.table("users")
     *         .where("active", true)
     *         .whereIn("id", admins)
     *         .parameterizedSql();
     * // SELECT * FROM users WHERE active = ? AND id IN (SELECT user_id FROM roles WHERE name = ?)
     * // [true, "admin"]
     * }</pre>
     *
     * @param column   the column name
     * @param subquery the SELECT whose result set to match
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     */
    public T whereIn(String column, QueryBuilder subquery) {
        wheres.add(WhereClause.inSubquery(WhereType.AND, column, checkSubquery(subquery)));
        return self();
    }

    /**
     * {@code OR column IN (SELECT ...)}
     *
     * @param column   the column name
     * @param subquery the SELECT whose result set to match
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     * @see #whereIn(String, QueryBuilder)
     */
    public T orWhereIn(String column, QueryBuilder subquery) {
        wheres.add(WhereClause.inSubquery(WhereType.OR, column, checkSubquery(subquery)));
        return self();
    }

    /**
     * {@code AND column NOT IN (SELECT ...)}
     *
     * @param column   the column name
     * @param subquery the SELECT whose result set to exclude
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     * @see #whereIn(String, QueryBuilder)
     */
    public T whereNotIn(String column, QueryBuilder subquery) {
        wheres.add(WhereClause.notInSubquery(WhereType.AND, column, checkSubquery(subquery)));
        return self();
    }

    /**
     * {@code OR column NOT IN (SELECT ...)}
     *
     * @param column   the column name
     * @param subquery the SELECT whose result set to exclude
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     * @see #whereIn(String, QueryBuilder)
     */
    public T orWhereNotIn(String column, QueryBuilder subquery) {
        wheres.add(WhereClause.notInSubquery(WhereType.OR, column, checkSubquery(subquery)));
        return self();
    }

    /**
     * {@code AND EXISTS (SELECT ...)}
     *
     * <p>The subquery is held by reference and rendered each time this builder
     * produces SQL. With {@code parameterizedSql()}, the subquery's parameters
     * are inserted into this builder's parameter list at the subquery's
     * position, so placeholder order is preserved.
     *
     * <p>To correlate the subquery with the outer query, compare columns with
     * {@link #whereColumn(String, String)} on the subquery, qualifying names
     * with their tables:
     *
     * <pre>{@code
     * QueryBuilder paidOrders = DynamicQuery.table("orders")
     *         .select("1")
     *         .whereColumn("orders.user_id", "users.id")
     *         .where("orders.status", "paid");
     *
     * DynamicQuery.table("users")
     *         .where("active", true)
     *         .whereExists(paidOrders)
     *         .parameterizedSql();
     * // SELECT * FROM users WHERE active = ? AND EXISTS
     * //   (SELECT 1 FROM orders WHERE orders.user_id = users.id AND orders.status = ?)
     * // [true, "paid"]
     * }</pre>
     *
     * @param subquery the SELECT that must return at least one row
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     */
    public T whereExists(QueryBuilder subquery) {
        wheres.add(WhereClause.exists(WhereType.AND, checkSubquery(subquery)));
        return self();
    }

    /**
     * {@code OR EXISTS (SELECT ...)}
     *
     * @param subquery the SELECT that must return at least one row
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     * @see #whereExists(QueryBuilder)
     */
    public T orWhereExists(QueryBuilder subquery) {
        wheres.add(WhereClause.exists(WhereType.OR, checkSubquery(subquery)));
        return self();
    }

    /**
     * {@code AND NOT EXISTS (SELECT ...)}
     *
     * @param subquery the SELECT that must return no rows
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     * @see #whereExists(QueryBuilder)
     */
    public T whereNotExists(QueryBuilder subquery) {
        wheres.add(WhereClause.notExists(WhereType.AND, checkSubquery(subquery)));
        return self();
    }

    /**
     * {@code OR NOT EXISTS (SELECT ...)}
     *
     * @param subquery the SELECT that must return no rows
     * @return this builder
     * @throws NullPointerException     if {@code subquery} is null
     * @throws IllegalArgumentException if {@code subquery} is this builder or
     *                                  already contains this builder as a subquery
     * @see #whereExists(QueryBuilder)
     */
    public T orWhereNotExists(QueryBuilder subquery) {
        wheres.add(WhereClause.notExists(WhereType.OR, checkSubquery(subquery)));
        return self();
    }

    /**
     * Rejects a subquery that would make this builder reference itself,
     * directly or through nested subqueries, which would recurse forever
     * when rendering. Every subquery edge is added through this check, so
     * rejecting at add time is enough to keep the graph acyclic.
     */
    private QueryBuilder checkSubquery(QueryBuilder subquery) {
        Objects.requireNonNull(subquery, "subquery");
        if (subquery == this || subquery.referencesSubquery(this)) {
            throw new IllegalArgumentException("A query cannot be used as its own subquery");
        }
        return subquery;
    }

    /**
     * Returns whether {@code target} appears anywhere in this builder's
     * subquery tree.
     *
     * @param target the builder to look for
     * @return {@code true} if {@code target} is a direct or nested subquery
     */
    final boolean referencesSubquery(WhereCapableBuilder<?> target) {
        for (WhereClause w : wheres) {
            QueryBuilder sub = w.getSubquery();
            if (sub != null && (sub == target || sub.referencesSubquery(target))) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code AND column IS NULL}
     *
     * @param column the column name
     * @return this builder
     */
    public T whereNull(String column) {
        wheres.add(WhereClause.isNull(WhereType.AND, column));
        return self();
    }

    /**
     * {@code OR column IS NULL}
     *
     * @param column the column name
     * @return this builder
     */
    public T orWhereNull(String column) {
        wheres.add(WhereClause.isNull(WhereType.OR, column));
        return self();
    }

    /**
     * {@code AND column IS NOT NULL}
     *
     * @param column the column name
     * @return this builder
     */
    public T whereNotNull(String column) {
        wheres.add(WhereClause.isNotNull(WhereType.AND, column));
        return self();
    }

    /**
     * {@code OR column IS NOT NULL}
     *
     * @param column the column name
     * @return this builder
     */
    public T orWhereNotNull(String column) {
        wheres.add(WhereClause.isNotNull(WhereType.OR, column));
        return self();
    }

    /**
     * {@code AND column LIKE pattern} — caller supplies wildcards.
     *
     * @param column the column name
     * @param pattern the LIKE pattern, including any wildcards
     * @return this builder
     */
    public T whereLike(String column, String pattern) {
        wheres.add(WhereClause.like(WhereType.AND, column, pattern, null));
        return self();
    }

    /**
     * {@code OR column LIKE pattern} — caller supplies wildcards.
     *
     * @param column the column name
     * @param pattern the LIKE pattern, including any wildcards
     * @return this builder
     */
    public T orWhereLike(String column, String pattern) {
        wheres.add(WhereClause.like(WhereType.OR, column, pattern, null));
        return self();
    }

    /**
     * {@code AND column NOT LIKE pattern} — caller supplies wildcards.
     *
     * @param column the column name
     * @param pattern the LIKE pattern, including any wildcards
     * @return this builder
     */
    public T whereNotLike(String column, String pattern) {
        wheres.add(WhereClause.notLike(WhereType.AND, column, pattern, null));
        return self();
    }

    /**
     * {@code OR column NOT LIKE pattern} — caller supplies wildcards.
     *
     * @param column the column name
     * @param pattern the LIKE pattern, including any wildcards
     * @return this builder
     */
    public T orWhereNotLike(String column, String pattern) {
        wheres.add(WhereClause.notLike(WhereType.OR, column, pattern, null));
        return self();
    }

    /**
     * {@code AND column LIKE '%value%'} — wildcards in {@code value} match literally.
     *
     * @param column the column name
     * @param value the text to match literally
     * @return this builder
     */
    public T whereContains(String column, String value) {
        return escapedLike(WhereType.AND, column, "%" + SqlFormatter.escapeLike(value) + "%");
    }

    /**
     * {@code OR column LIKE '%value%'} — wildcards in {@code value} match literally.
     *
     * @param column the column name
     * @param value the text to match literally
     * @return this builder
     */
    public T orWhereContains(String column, String value) {
        return escapedLike(WhereType.OR, column, "%" + SqlFormatter.escapeLike(value) + "%");
    }

    /**
     * {@code AND column LIKE 'value%'} — wildcards in {@code value} match literally.
     *
     * @param column the column name
     * @param value the text to match literally
     * @return this builder
     */
    public T whereStartsWith(String column, String value) {
        return escapedLike(WhereType.AND, column, SqlFormatter.escapeLike(value) + "%");
    }

    /**
     * {@code OR column LIKE 'value%'} — wildcards in {@code value} match literally.
     *
     * @param column the column name
     * @param value the text to match literally
     * @return this builder
     */
    public T orWhereStartsWith(String column, String value) {
        return escapedLike(WhereType.OR, column, SqlFormatter.escapeLike(value) + "%");
    }

    /**
     * {@code AND column LIKE '%value'} — wildcards in {@code value} match literally.
     *
     * @param column the column name
     * @param value the text to match literally
     * @return this builder
     */
    public T whereEndsWith(String column, String value) {
        return escapedLike(WhereType.AND, column, "%" + SqlFormatter.escapeLike(value));
    }

    /**
     * {@code OR column LIKE '%value'} — wildcards in {@code value} match literally.
     *
     * @param column the column name
     * @param value the text to match literally
     * @return this builder
     */
    public T orWhereEndsWith(String column, String value) {
        return escapedLike(WhereType.OR, column, "%" + SqlFormatter.escapeLike(value));
    }

    private T escapedLike(WhereType connector, String column, String pattern) {
        wheres.add(WhereClause.like(connector, column, pattern, SqlFormatter.LIKE_ESCAPE));
        return self();
    }

    /**
     * {@code AND <rawSql>} — caller is responsible for correct SQL.
     *
     * @param rawSql the SQL fragment, inserted verbatim
     * @return this builder
     */
    public T whereRaw(String rawSql) {
        wheres.add(WhereClause.raw(WhereType.AND, rawSql));
        return self();
    }

    /**
     * {@code OR <rawSql>} — caller is responsible for correct SQL.
     *
     * @param rawSql the SQL fragment, inserted verbatim
     * @return this builder
     */
    public T orWhereRaw(String rawSql) {
        wheres.add(WhereClause.raw(WhereType.OR, rawSql));
        return self();
    }

    // =========================================================================
    // Protected builder helpers
    // =========================================================================

    /**
     * Returns clauses to prepend before user-supplied WHERE predicates.
     *
     * <p>The default implementation returns an empty list. Subclasses
     * (e.g. {@code QueryBuilder} for soft-delete filtering) may override this
     * to inject automatic conditions without touching the user-visible
     * {@code wheres} list.
     *
     * @return the clauses to emit before the user-supplied predicates
     */
    protected List<WhereClause> prependWhereClauses() {
        return List.of();
    }

    /**
     * Appends a WHERE clause to {@code sb}.
     *
     * <p>Prepended clauses (from {@link #prependWhereClauses()}) are emitted
     * first, followed by user-added predicates.
     *
     * @param sb     the SQL being built
     * @param params if non-null, values are replaced with {@code ?} and
     *               appended to this list; if null, values are inlined.
     */
    protected void buildWhere(StringBuilder sb, List<Object> params) {
        List<WhereClause> prepended = prependWhereClauses();
        if (prepended.isEmpty() && wheres.isEmpty()) return;

        sb.append(" WHERE ");
        int i = 0;
        for (WhereClause w : prepended) {
            if (i > 0) sb.append(' ').append(w.getConnector()).append(' ');
            appendWhereClause(sb, w, params);
            i++;
        }
        for (WhereClause w : wheres) {
            if (i > 0) sb.append(' ').append(w.getConnector()).append(' ');
            appendWhereClause(sb, w, params);
            i++;
        }
    }

    /**
     * Appends {@code (subquery SQL)}. In parameterized mode the subquery's
     * parameters are added to {@code params} at this point, so they line up
     * with the subquery's placeholders in the outer SQL.
     */
    private static void appendSubquery(StringBuilder sb, QueryBuilder subquery, List<Object> params) {
        sb.append('(');
        if (params != null) {
            ParameterizedQuery sub = subquery.parameterizedSql();
            sb.append(sub.sql());
            params.addAll(sub.parameters());
        } else {
            sb.append(subquery.sql());
        }
        sb.append(')');
    }

    private static void appendWhereClause(StringBuilder sb, WhereClause w, List<Object> params) {
        switch (w.getKind()) {
            case BASIC -> {
                sb.append(w.getColumn()).append(' ').append(w.getOperator()).append(' ');
                if (params != null) {
                    sb.append('?');
                    params.add(w.getValue());
                } else {
                    sb.append(SqlFormatter.format(w.getValue()));
                }
            }
            case COLUMN -> sb.append(w.getColumn()).append(' ').append(w.getOperator())
                             .append(' ').append(w.getOtherColumn());
            case IN -> {
                sb.append(w.getColumn()).append(" IN ");
                if (params != null) {
                    sb.append(SqlFormatter.placeholders(w.getValues().size()));
                    params.addAll(w.getValues());
                } else {
                    sb.append(SqlFormatter.formatList(w.getValues()));
                }
            }
            case NOT_IN -> {
                sb.append(w.getColumn()).append(" NOT IN ");
                if (params != null) {
                    sb.append(SqlFormatter.placeholders(w.getValues().size()));
                    params.addAll(w.getValues());
                } else {
                    sb.append(SqlFormatter.formatList(w.getValues()));
                }
            }
            case IN_SUBQUERY, NOT_IN_SUBQUERY -> {
                sb.append(w.getColumn())
                  .append(w.getKind() == WhereClause.Kind.IN_SUBQUERY ? " IN " : " NOT IN ");
                appendSubquery(sb, w.getSubquery(), params);
            }
            case EXISTS, NOT_EXISTS -> {
                sb.append(w.getKind() == WhereClause.Kind.EXISTS ? "EXISTS " : "NOT EXISTS ");
                appendSubquery(sb, w.getSubquery(), params);
            }
            case LIKE, NOT_LIKE -> {
                sb.append(w.getColumn())
                  .append(w.getKind() == WhereClause.Kind.LIKE ? " LIKE " : " NOT LIKE ");
                if (params != null) {
                    sb.append('?');
                    params.add(w.getValue());
                } else {
                    sb.append(SqlFormatter.format(w.getValue()));
                }
                if (w.getEscape() != null) {
                    sb.append(" ESCAPE ").append(SqlFormatter.format(String.valueOf(w.getEscape())));
                }
            }
            case NULL     -> sb.append(w.getColumn()).append(" IS NULL");
            case NOT_NULL -> sb.append(w.getColumn()).append(" IS NOT NULL");
            case RAW      -> sb.append(w.getRawSql());
        }
    }

    /**
     * Copies a collection of arbitrary element type into a mutable {@code List<Object>}.
     *
     * @param values the values to copy
     * @return a new list containing {@code values}
     */
    protected static List<Object> toObjectList(Collection<?> values) {
        return new ArrayList<>(values);
    }
}

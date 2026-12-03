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
package com.dersoltech.dynamicquery.clauses;

import com.dersoltech.dynamicquery.builder.QueryBuilder;
import com.dersoltech.dynamicquery.enums.WhereType;
import com.dersoltech.dynamicquery.util.SqlValidation;

import java.util.List;
import java.util.Objects;

/**
 * Represents a single predicate in a WHERE clause.
 *
 * <p>Use the static factory methods instead of constructing directly.
 */
public final class WhereClause {

    /** The shape of a WHERE predicate. */
    public enum Kind {
        /** A {@code column operator value} comparison. */
        BASIC,
        /** A {@code column operator otherColumn} comparison; binds no parameter. */
        COLUMN,
        /** {@code column IN (...)}. */
        IN,
        /** {@code column NOT IN (...)}. */
        NOT_IN,
        /** {@code column IN (SELECT ...)}. */
        IN_SUBQUERY,
        /** {@code column NOT IN (SELECT ...)}. */
        NOT_IN_SUBQUERY,
        /** {@code EXISTS (SELECT ...)}. */
        EXISTS,
        /** {@code NOT EXISTS (SELECT ...)}. */
        NOT_EXISTS,
        /** {@code column IS NULL}. */
        NULL,
        /** {@code column IS NOT NULL}. */
        NOT_NULL,
        /** {@code column LIKE pattern}. */
        LIKE,
        /** {@code column NOT LIKE pattern}. */
        NOT_LIKE,
        /** A raw SQL fragment inserted verbatim. */
        RAW
    }

    private final WhereType connector;
    private final Kind kind;

    // BASIC / LIKE / NOT_LIKE
    private final String column;
    private final String operator;
    private final Object value;

    // IN / NOT_IN
    private final List<Object> values;

    // RAW
    private final String rawSql;

    // LIKE / NOT_LIKE — null means no ESCAPE clause
    private final Character escape;

    // IN_SUBQUERY / NOT_IN_SUBQUERY / EXISTS / NOT_EXISTS
    private final QueryBuilder subquery;

    // COLUMN — the right-hand column reference
    private final String otherColumn;

    // -------------------------------------------------------------------------
    // Private constructors — callers use factories below
    // -------------------------------------------------------------------------

    private WhereClause(WhereType connector, Kind kind,
                        String column, String operator, Object value,
                        List<Object> values, String rawSql, Character escape,
                        QueryBuilder subquery) {
        this(connector, kind, column, operator, value, values, rawSql, escape, subquery, null);
    }

    private WhereClause(WhereType connector, Kind kind,
                        String column, String operator, Object value,
                        List<Object> values, String rawSql, Character escape,
                        QueryBuilder subquery, String otherColumn) {
        this.connector = connector;
        this.kind      = kind;
        this.column    = column;
        this.operator  = operator;
        this.value     = value;
        this.values    = values;
        this.rawSql    = rawSql;
        this.escape    = escape;
        this.subquery  = subquery;
        this.otherColumn = otherColumn;
    }

    // -------------------------------------------------------------------------
    // Factories
    // -------------------------------------------------------------------------

    /**
     * Creates a {@code column operator value} predicate.
     *
     * <p>The column is written into the SQL as given. The operator is
     * validated with {@link SqlValidation#requireValueOperator(String)}.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name or expression
     * @param operator  one of {@code = <> != < <= > >=}, {@code LIKE}, {@code NOT LIKE},
     *                  {@code ILIKE} or {@code NOT ILIKE}; case and whitespace are normalized
     * @param value     the value to compare against
     * @return the new predicate
     * @throws NullPointerException     if {@code operator} is null
     * @throws IllegalArgumentException if {@code operator} is not allowed
     */
    public static WhereClause basic(WhereType connector,
                                    String column, String operator, Object value) {
        return new WhereClause(connector, Kind.BASIC, column,
                SqlValidation.requireValueOperator(operator), value, null, null, null, null);
    }

    /**
     * Creates a {@code column operator otherColumn} predicate comparing two
     * columns. Both column references and the operator are validated, since
     * they are written into the SQL rather than bound as parameters.
     *
     * @param connector   how this predicate joins the previous one
     * @param column      the left-hand column reference, e.g. {@code orders.user_id}
     * @param operator    one of {@code = <> != < <= > >=}; surrounding whitespace is ignored
     * @param otherColumn the right-hand column reference, e.g. {@code users.id}
     * @return the new predicate
     * @throws NullPointerException     if any argument is null
     * @throws IllegalArgumentException if a column is not a plain column reference
     *                                  or the operator is not an allowed comparison
     */
    public static WhereClause column(WhereType connector,
                                     String column, String operator, String otherColumn) {
        Objects.requireNonNull(connector, "connector");
        return new WhereClause(connector, Kind.COLUMN,
                SqlValidation.requireColumnReference(column, "column"),
                SqlValidation.requireComparisonOperator(operator),
                null, null, null, null, null,
                SqlValidation.requireColumnReference(otherColumn, "other column"));
    }

    /**
     * Creates a {@code column IN (...)} predicate.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @param values    the values to match; copied defensively
     * @return the new predicate
     */
    public static WhereClause in(WhereType connector, String column, List<Object> values) {
        return new WhereClause(connector, Kind.IN, column, null, null, List.copyOf(values), null, null, null);
    }

    /**
     * Creates a {@code column NOT IN (...)} predicate.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @param values    the values to exclude; copied defensively
     * @return the new predicate
     */
    public static WhereClause notIn(WhereType connector, String column, List<Object> values) {
        return new WhereClause(connector, Kind.NOT_IN, column, null, null, List.copyOf(values), null, null, null);
    }

    /**
     * Creates a {@code column IN (SELECT ...)} predicate.
     *
     * <p>The subquery is held by reference and rendered each time the outer
     * query is built, so later changes to it are reflected in the outer SQL.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @param subquery  the SELECT whose result set to match
     * @return the new predicate
     * @throws NullPointerException if {@code subquery} is null
     */
    public static WhereClause inSubquery(WhereType connector, String column, QueryBuilder subquery) {
        return new WhereClause(connector, Kind.IN_SUBQUERY, column, null, null, null, null, null,
                Objects.requireNonNull(subquery, "subquery"));
    }

    /**
     * Creates a {@code column NOT IN (SELECT ...)} predicate.
     *
     * <p>The subquery is held by reference and rendered each time the outer
     * query is built, so later changes to it are reflected in the outer SQL.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @param subquery  the SELECT whose result set to exclude
     * @return the new predicate
     * @throws NullPointerException if {@code subquery} is null
     */
    public static WhereClause notInSubquery(WhereType connector, String column, QueryBuilder subquery) {
        return new WhereClause(connector, Kind.NOT_IN_SUBQUERY, column, null, null, null, null, null,
                Objects.requireNonNull(subquery, "subquery"));
    }

    /**
     * Creates an {@code EXISTS (SELECT ...)} predicate.
     *
     * <p>The subquery is held by reference and rendered each time the outer
     * query is built, so later changes to it are reflected in the outer SQL.
     *
     * @param connector how this predicate joins the previous one
     * @param subquery  the SELECT that must return at least one row
     * @return the new predicate
     * @throws NullPointerException if {@code subquery} is null
     */
    public static WhereClause exists(WhereType connector, QueryBuilder subquery) {
        return new WhereClause(connector, Kind.EXISTS, null, null, null, null, null, null,
                Objects.requireNonNull(subquery, "subquery"));
    }

    /**
     * Creates a {@code NOT EXISTS (SELECT ...)} predicate.
     *
     * <p>The subquery is held by reference and rendered each time the outer
     * query is built, so later changes to it are reflected in the outer SQL.
     *
     * @param connector how this predicate joins the previous one
     * @param subquery  the SELECT that must return no rows
     * @return the new predicate
     * @throws NullPointerException if {@code subquery} is null
     */
    public static WhereClause notExists(WhereType connector, QueryBuilder subquery) {
        return new WhereClause(connector, Kind.NOT_EXISTS, null, null, null, null, null, null,
                Objects.requireNonNull(subquery, "subquery"));
    }

    /**
     * Creates a {@code column IS NULL} predicate.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @return the new predicate
     */
    public static WhereClause isNull(WhereType connector, String column) {
        return new WhereClause(connector, Kind.NULL, column, null, null, null, null, null, null);
    }

    /**
     * Creates a {@code column IS NOT NULL} predicate.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @return the new predicate
     */
    public static WhereClause isNotNull(WhereType connector, String column) {
        return new WhereClause(connector, Kind.NOT_NULL, column, null, null, null, null, null, null);
    }

    /**
     * Creates a {@code column LIKE pattern} predicate.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @param pattern   the LIKE pattern
     * @param escape    the ESCAPE character, or {@code null} for no ESCAPE clause
     * @return the new predicate
     */
    public static WhereClause like(WhereType connector,
                                   String column, String pattern, Character escape) {
        return new WhereClause(connector, Kind.LIKE, column, null, pattern, null, null, escape, null);
    }

    /**
     * Creates a {@code column NOT LIKE pattern} predicate.
     *
     * @param connector how this predicate joins the previous one
     * @param column    the column name
     * @param pattern   the LIKE pattern
     * @param escape    the ESCAPE character, or {@code null} for no ESCAPE clause
     * @return the new predicate
     */
    public static WhereClause notLike(WhereType connector,
                                      String column, String pattern, Character escape) {
        return new WhereClause(connector, Kind.NOT_LIKE, column, null, pattern, null, null, escape, null);
    }

    /**
     * Creates a predicate from a raw SQL fragment.
     *
     * @param connector how this predicate joins the previous one
     * @param rawSql    the SQL fragment, inserted verbatim
     * @return the new predicate
     */
    public static WhereClause raw(WhereType connector, String rawSql) {
        return new WhereClause(connector, Kind.RAW, null, null, null, null, rawSql, null, null);
    }

    // -------------------------------------------------------------------------
    // Accessors
    // -------------------------------------------------------------------------

    /** {@return how this predicate joins the previous one} */
    public WhereType getConnector() { return connector; }
    /** {@return the shape of this predicate} */
    public Kind      getKind()      { return kind; }
    /** {@return the column name, or {@code null} for {@link Kind#RAW}} */
    public String    getColumn()    { return column; }
    /** {@return the comparison operator; set only for {@link Kind#BASIC} and {@link Kind#COLUMN}} */
    public String    getOperator()  { return operator; }
    /** {@return the comparison value or LIKE pattern, or {@code null} if not applicable} */
    public Object    getValue()     { return value; }
    /** {@return the IN / NOT IN values, or {@code null} if not applicable} */
    public List<Object> getValues() { return values; }
    /** {@return the raw SQL fragment, or {@code null} unless {@link Kind#RAW}} */
    public String    getRawSql()    { return rawSql; }
    /** {@return the LIKE ESCAPE character, or {@code null} for no ESCAPE clause} */
    public Character getEscape()    { return escape; }
    /**
     * {@return the subquery, or {@code null} unless the kind is {@link Kind#IN_SUBQUERY},
     * {@link Kind#NOT_IN_SUBQUERY}, {@link Kind#EXISTS} or {@link Kind#NOT_EXISTS}}
     */
    public QueryBuilder getSubquery() { return subquery; }
    /** {@return the right-hand column reference, or {@code null} unless {@link Kind#COLUMN}} */
    public String    getOtherColumn() { return otherColumn; }
}

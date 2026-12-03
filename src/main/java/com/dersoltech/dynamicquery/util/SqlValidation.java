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
package com.dersoltech.dynamicquery.util;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates SQL fragments that are written into a statement as-is rather
 * than bound as parameters.
 *
 * <p>These checks stop a fragment from carrying anything other than what it
 * claims to be, which prevents SQL injection through it. They do not stop a
 * valid name from pointing at a column the caller did not intend, so
 * untrusted names should still be allow-listed.
 */
public final class SqlValidation {

    /** Operators that compare two scalar expressions. */
    private static final Set<String> COMPARISON_OPERATORS =
            Set.of("=", "<>", "!=", "<", "<=", ">", ">=");

    /** Operators allowed between a column and a bound value. */
    private static final Set<String> VALUE_OPERATORS = Set.of(
            "=", "<>", "!=", "<", "<=", ">", ">=", "LIKE", "NOT LIKE", "ILIKE", "NOT ILIKE");

    /**
     * One identifier part: unquoted (letters, digits, {@code _}, {@code $};
     * not starting with a digit or {@code $}), or a non-empty quoted name in
     * {@code "..."}, {@code `...`} or {@code [...]} that does not contain its
     * own closing quote character, so it cannot end the identifier early.
     */
    private static final String PART =
            "(?:[\\p{L}_][\\p{L}\\p{N}_$]*"
            + "|\"[^\"\\x00]+\""
            + "|`[^`\\x00]+`"
            + "|\\[[^\\]\\x00]+])";

    /** One or more parts separated by dots, e.g. {@code schema.table.column}. */
    private static final Pattern COLUMN_REFERENCE =
            Pattern.compile(PART + "(?:\\." + PART + ")*");

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private SqlValidation() {}

    /**
     * Checks that {@code column} is a plain, optionally qualified column
     * reference such as {@code id}, {@code users.id} or {@code "order".id},
     * and nothing else: no whitespace, expressions, wildcards or comments.
     *
     * @param column the column reference to check
     * @param what   a short description used in error messages
     * @return {@code column}, unchanged
     * @throws NullPointerException     if {@code column} is null
     * @throws IllegalArgumentException if {@code column} is not a column reference
     */
    public static String requireColumnReference(String column, String what) {
        Objects.requireNonNull(column, what);
        if (!COLUMN_REFERENCE.matcher(column).matches()) {
            throw new IllegalArgumentException(
                    "Invalid " + what + ": '" + column + "' is not a column reference");
        }
        return column;
    }

    /**
     * Checks that {@code operator} is one of {@code = <> != < <= > >=}.
     * Surrounding whitespace is ignored.
     *
     * @param operator the operator to check
     * @return the operator with surrounding whitespace removed
     * @throws NullPointerException     if {@code operator} is null
     * @throws IllegalArgumentException if {@code operator} is not an allowed comparison operator
     */
    public static String requireComparisonOperator(String operator) {
        Objects.requireNonNull(operator, "operator");
        String op = operator.strip();
        if (!COMPARISON_OPERATORS.contains(op)) {
            throw new IllegalArgumentException("Unsupported comparison operator: '" + operator
                    + "' (expected one of =, <>, !=, <, <=, >, >=)");
        }
        return op;
    }

    /**
     * Checks that {@code operator} can sit between a column and a bound
     * value: one of {@code = <> != < <= > >=}, {@code LIKE},
     * {@code NOT LIKE}, {@code ILIKE} or {@code NOT ILIKE}. Keywords are
     * case-insensitive; surrounding whitespace is ignored and inner
     * whitespace may be any run of spaces.
     *
     * @param operator the operator to check
     * @return the operator, upper-cased with whitespace normalized
     * @throws NullPointerException     if {@code operator} is null
     * @throws IllegalArgumentException if {@code operator} is not allowed
     */
    public static String requireValueOperator(String operator) {
        Objects.requireNonNull(operator, "operator");
        String op = WHITESPACE.matcher(operator.strip()).replaceAll(" ").toUpperCase(Locale.ROOT);
        if (!VALUE_OPERATORS.contains(op)) {
            throw new IllegalArgumentException("Unsupported operator: '" + operator
                    + "' (expected one of =, <>, !=, <, <=, >, >=, LIKE, NOT LIKE, ILIKE,"
                    + " NOT ILIKE; use whereRaw / havingRaw for anything else)");
        }
        return op;
    }
}

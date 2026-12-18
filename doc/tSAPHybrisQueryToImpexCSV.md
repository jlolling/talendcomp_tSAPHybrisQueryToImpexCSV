# tSAPHybrisQueryToImpexCSV

Talend component that runs any SQL query and turns every result row into a data line in the CSV format of SAP Hybris (SAP Commerce) Impex files. Selected columns can be delivered separately in the output flow, for example as keys.

> **Applies to:** component version 1.3 (`pom.xml`), code state December 2026.

## Contents

1. [How it works](#how-it-works)
2. [Installation](#installation)
3. [Quick start](#quick-start)
4. [Basic settings](#basic-settings)
5. [Advanced settings](#advanced-settings)
6. [The CSV line](#the-csv-line)
7. [Separate output columns](#separate-output-columns)
8. [Return values](#return-values)
9. [Scenario](#scenario)
10. [Known limitations](#known-limitations)
11. [Troubleshooting](#troubleshooting)

## How it works

1. The component takes the JDBC connection of a connection component (`tDBConnection`, `tMysqlConnection` ...) and runs the query.
2. For every result row it builds **one CSV line** from all result columns that are not excluded, in the order of the query.
3. The columns of the schema are filled **by name** from the result row, not by position: a schema column `code` gets the value of the result column `CODE`, wherever it is in the query.
4. The CSV line is written into the schema column chosen as *Column for CSV content*.

The CSV line is the data part of an Impex file. The header line (`INSERT_UPDATE Product;code[unique=true];name[lang=en]`) is not created; it is written by the job, for example in a `tFileOutputDelimited` header or a `tJava`.

## Installation

- Since version 1.3 the component is built for **Java 17**. It needs a Talend Studio and a job runtime with Java 17 (Talend 8 or [Talaxie](https://talaxie.github.io/)).
- Download the component from the [Releases](https://github.com/jlolling/talendcomp_tSAPHybrisQueryToImpexCSV/releases) of the project, or build it with `mvn install` (folder `target/components/tSAPHybrisQueryToImpexCSV`).
- Copy the folder `tSAPHybrisQueryToImpexCSV` into the user component folder of your Studio.
- The component is in the palette under **Business/Hybris**.
- The JDBC driver comes with the connection component, the component itself has no driver.

## Quick start

1. Place a connection component, for example `tDBConnection`, and connect it with *OnSubjobOk* to the subjob of this component.
2. **Database Connection:** choose the connection component.
3. **Schema:** add a column `impex_row` (String) and, if needed, key columns like `code` (String).
4. **Column for CSV content:** `impex_row`.
5. **SQL Query:** `"select code, name, price from product"`.
6. Connect the output flow to a `tLogRow` and run the job. For the product `P1` the line is `;"Name of P1";12.5` and `code` contains `P1`.

## Basic settings

The column *Input* names the kind of field:

| Input | Meaning |
|---|---|
| **Java code** (type) | Text field. The content is put into the generated job code as a Java expression of the given type: text in double quotes (`"select ..."`), numbers without. Context variables and `globalMap` values are possible (`context.query_code`). |
| **Component** | A component of the job. |
| **Column** | A column of the schema. |
| **Table** | One row per schema column with check boxes. Fixed when the job code is generated. |

| Setting (UI label) | Internal name | Input | Required | Default | Description |
|---|---|---|---|---|---|
| Database Connection | `CONNECTION` | Component | yes | – | The connection component whose JDBC connection is used. Every component with `Connection` in its name can be chosen. |
| Schema | `SCHEMA` | Schema | yes | – | Columns of the output flow: the column for the CSV line and the columns delivered separately. |
| Configure separate extracted columns | `COLUMN_CONFIG` | Table | | all checked | One row per schema column (except the CSV column). **Exclude column from CSV**: checked (default) means the result column of this name is not part of the CSV line, it is only delivered in its schema column. Unchecked: the column is in the CSV line and in its schema column. |
| Column for CSV content | `CSV_COLUMN` | Column | yes | – | The schema column (String) that gets the CSV line. |
| SQL Query | `QUERY` | Java code (String) | | `"SELECT * FROM table"` | The query. Line breaks in the field are part of the query, like in the database input components. Do not break lines outside of string literals. |

## Advanced settings

| Setting (UI label) | Internal name | Input | Default | Description |
|---|---|---|---|---|
| Fetch Size | `FETCH_SIZE` | Java code (Integer) | `10000` | Number of rows the JDBC driver fetches per round trip. Empty means `10000`. Some drivers ignore it (MySQL) or use it only without auto commit (PostgreSQL), see [Known limitations](#known-limitations). |

## The CSV line

Every result column that is not excluded becomes one field. **Every field starts with `;`**, the line has no separator at the end: three columns give `;a;b;c`. This is the format of an Impex data line, whose first field (the mode column of the header) stays empty.

The type of a result column is taken from the JDBC type of the driver; the type name of the database is only used if the JDBC type is unknown.

| Result column type | Field |
|---|---|
| Text (`CHAR`, `VARCHAR`, `NVARCHAR`, `TEXT` ...) and `CLOB`, `NCLOB` | in double quotes, a `"` inside is doubled: `Say "hi"` gives `"Say ""hi"""`. An empty text is written like `null`. |
| `INTEGER`, `SMALLINT`, `TINYINT` | the number: `3` |
| `BIGINT` | the number: `1234567` |
| `NUMERIC`, `DECIMAL`, `NUMBER`, `DOUBLE`, `FLOAT`, `REAL` | as Java `double`: `12.50` gives `12.5`, `100` gives `100.0`, very large or small values use the exponent form (`1.0E10`). |
| `DATE`, `TIME`, `TIMESTAMP` | the date as `yyyy-MM-dd`, the time is cut off. In the Impex header use `[dateformat=yyyy-MM-dd]`. |
| `BOOLEAN`, `BIT` | `true` or `false` |
| other types | the value as text (`toString()`), not quoted |
| `null` | empty field: `;` |

## Separate output columns

Every schema column (except the CSV column) is filled from the result column with the same name (case is ignored). The result column must exist in the query, otherwise reading the row fails. The value is converted to the type of the schema column:

| Schema type | Conversion |
|---|---|
| String | text as is; numbers with all digits, without grouping and exponent (`1234567`, `12.50`); dates as `yyyy-MM-dd HH:mm:ss.SSS`. An empty text becomes `null`. |
| Integer, Long, Short, Byte, Double, Float | from numbers; text is parsed as number. |
| BigDecimal | exact: a `double` 0.1 gives `0.1`. |
| Boolean | from `BOOLEAN` columns; numbers > 0 are `true`; text `true`, `t`, `1`, `yes`, `y`, `ja`, `j`, `x` ... is `true`, `false`, `f`, `0`, `no`, `n`, `nein`, `-` ... is `false`. |
| Date | from date and timestamp columns; text is parsed with the **date pattern** of the schema column. |
| Character | the first character of the text. |
| byte[] | from binary columns and BLOBs. |
| Object, List, Document ... | the value as the JDBC driver delivers it. |

A `null` value in a **not nullable** schema column stops the job: `Get value for column: name failed: For column: name null value detected but column is configured as not nullable`.

## Return values

| Name | Type | Available | Description |
|---|---|---|---|
| `NB_LINE` | Integer | after | Number of rows read. Without output flow the query runs, but no row is read: `0`. |
| `QUERY` | String | flow | The query that was run. |
| `ERROR_MESSAGE` | String | after | The error message if the query or reading a value failed. |

## Scenario

The query comes from a file (`tFileInputRaw`) into a context variable. The component runs it and delivers the CSV line `impex_row` and four key columns. A `tMap` writes the lines into a table from which the Impex files are created.

![Job design and settings](tSAPHybrisQueryToImpexCSV_job_design.png)

- The key columns `leading_entity`, `leading_business_hk`, `leading_meta_file_id` and `leading_meta_index_within_file` are excluded from the CSV line and only delivered separately.
- `impex_row` is the *Column for CSV content*.
- The query is `context.query_code`.

## Known limitations

- The component sets **auto commit** on the shared connection to `true` before it runs the query. An open transaction of other components on the same connection is committed then. With PostgreSQL the whole result is loaded into memory in auto commit mode, the fetch size has no effect.
- Dates in the CSV line have the fixed format `yyyy-MM-dd`, without time.
- Numbers in the CSV line are written as `double` (`100.0`, `1.0E10`). `DECIMAL` values with more than about 15 digits lose precision.
- Values of other types (for example JSON or UUID) are not quoted; a `;` or `"` in such a value breaks the line.
- The Impex header line is not created.

## Troubleshooting

| Message | Cause and solution |
|---|---|
| `No connection given!` | The connection component has not run before (it must be in an earlier subjob) or a wrong component is chosen. |
| `Connection is closed already` | The connection was closed before, for example by a `tDBClose` or a commit component with *close connection*. |
| `No query given!` | The query expression is empty, for example an unset context variable. |
| `Execute query failed: ... query: ...` | SQL error, the message contains the query. |
| `Fail to extract value from resultset for column=...` | A value of the CSV line could not be read with the detected type. The message names the column and its types. |
| `Get value for column: <col> failed: ...` | The schema column does not exist in the query result, its value is `null` but the column is not nullable, or the value cannot be converted to the schema type. |
| A field like `oracle.sql.CLOB@...` in the CSV line | Fixed in version 1.3. |

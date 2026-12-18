package de.jlo.talendcomp.hac.query2impex;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.math.BigDecimal;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Map;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.talend.core.model.metadata.IMetadataColumn;
import org.talend.core.model.metadata.types.JavaTypesManager;

import de.jlo.talendcomp.javajet.JavaSourceCompiler;
import de.jlo.talendcomp.javajet.JetComponent;
import de.jlo.talendcomp.javajet.mock.FakeConnection;
import de.jlo.talendcomp.javajet.mock.FakeMetadataColumn;
import de.jlo.talendcomp.javajet.mock.FakeMetadataTable;
import de.jlo.talendcomp.javajet.mock.FakeNode;
import de.jlo.talendcomp.javajet.mock.FakeProcess;

/**
 * Generates the job code from the real templates of tSAPHybrisQueryToImpexCSV (mock-talend-javajet),
 * compiles it and runs it against an in-memory H2 database.
 *
 * <pre>
 * tDBConnection_1 (conn_tDBConnection_1 in globalMap)
 * tSAPHybrisQueryToImpexCSV_1 --row1--&gt; tLogRow_1
 * </pre>
 */
public class TestTemplatesGenerated {

	/**
	 * Implemented by the compiled job class. A row is an Object[] with the values in schema order.
	 */
	public interface QueryJob {

		Map<String, Object> getGlobalMap();

		/**
		 * Runs begin and end of the component with the connection as conn_tDBConnection_1.
		 * @return the rows of the output flow (empty without output flow)
		 */
		List<Object[]> run(Connection connection) throws Exception;

	}

	private static JetComponent component;
	private static Connection connection;
	private static final SimpleDateFormat DF = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

	@BeforeClass
	public static void setup() throws Exception {
		component = JetComponent.load(Paths.get("src/main/components/tSAPHybrisQueryToImpexCSV"));
		connection = DriverManager.getConnection("jdbc:h2:mem:impex;DB_CLOSE_DELAY=-1");
		try (Statement st = connection.createStatement()) {
			st.execute("create table product ("
					+ "code varchar(20) not null, "
					+ "name varchar(100), "
					+ "price numeric(10,2), "
					+ "qty integer, "
					+ "stock bigint, "
					+ "rate double precision, "
					+ "created timestamp, "
					+ "active boolean, "
					+ "flag varchar(5), "
					+ "descr clob)");
			st.execute("insert into product values ('P1', 'Say \"hi\"', 12.50, 3, 1234567, 0.12345, timestamp '2019-05-24 10:30:00', true, 't', 'Long text; with separator')");
			st.execute("insert into product values ('P2', null, null, null, null, null, null, null, null, null)");
			st.execute("insert into product values ('P3', '', 100, 0, 0, 0, timestamp '2019-05-25 00:00:00', false, 'f', '')");
		}
	}

	@AfterClass
	public static void tearDown() throws Exception {
		connection.close();
	}

	/**
	 * Builds the job.
	 * @param schema the schema of the component (and of the output flow)
	 * @param csvColumn the column for the CSV line (or null)
	 * @param query the query as Java expression
	 * @param includeInCsv schema columns which shall also be part of the CSV line (exclude unchecked)
	 */
	private static QueryJob createJob(FakeMetadataTable schema, String csvColumn, String query, boolean withOutput, String... includeInCsv) throws Exception {
		FakeProcess process = new FakeProcess("impex_job");
		process.addNode(new FakeNode("tDBConnection_1", "tDBConnection"));
		FakeNode node = process.addNode(component.createNode("tSAPHybrisQueryToImpexCSV_1"));
		node.setSchema(schema.copy("tSAPHybrisQueryToImpexCSV_1"));
		node.setParam("CONNECTION", "tDBConnection_1");
		if (csvColumn != null) {
			node.setParam("CSV_COLUMN", csvColumn);
		}
		node.setParam("QUERY", query);
		for (String col : includeInCsv) {
			node.setSchemaTableValue("COLUMN_CONFIG", col, "EXCLUDE_FROM_CSV", "false");
		}
		if (withOutput) {
			FakeNode target = process.addNode(new FakeNode("tLogRow_1", "tLogRow")).setSchema(schema.copy("tLogRow_1"));
			FakeConnection.connect(node, target, "row1");
		}
		String className = "QueryJob" + System.nanoTime();
		StringBuilder src = new StringBuilder();
		src.append("package jobgen;\n");
		// imported by every job Studio generates, the row structs use BigDecimal without package
		src.append("import java.math.BigDecimal;\n");
		src.append("public class ").append(className).append(" implements ").append(QueryJob.class.getCanonicalName()).append(" {\n");
		src.append("public final java.util.Map<String, Object> globalMap = new java.util.HashMap<>();\n");
		src.append("public java.util.Map<String, Object> getGlobalMap() { return globalMap; }\n");
		src.append(rowStruct("row1", schema));
		src.append("public java.util.List<Object[]> run(java.sql.Connection connection) throws Exception {\n");
		src.append("globalMap.put(\"conn_tDBConnection_1\", connection);\n");
		src.append("java.util.List<Object[]> result = new java.util.ArrayList<>();\n");
		if (withOutput) {
			src.append("row1Struct row1 = new row1Struct();\n");
		}
		src.append(component.generate(JetComponent.BEGIN, node));
		if (withOutput) {
			// the next component of the flow: inside the loop opened in begin
			src.append("result.add(new Object[] {");
			for (IMetadataColumn col : schema.getListColumns()) {
				src.append("row1.").append(col.getLabel()).append(", ");
			}
			src.append("});\n");
		}
		src.append(component.generate(JetComponent.END, node));
		src.append("return result;\n");
		src.append("}\n");
		src.append("}\n");
		Class<?> jobClass;
		try {
			jobClass = new JavaSourceCompiler().compile("jobgen." + className, src.toString());
		} catch (RuntimeException e) {
			throw new IllegalStateException(e.getMessage() + "\n----- generated job:\n" + withLineNumbers(src.toString()), e);
		}
		return (QueryJob) jobClass.getDeclaredConstructor().newInstance();
	}

	/**
	 * The row class as Studio generates it (rowXStruct).
	 */
	private static String rowStruct(String connName, FakeMetadataTable table) {
		StringBuilder sb = new StringBuilder("public static class " + connName + "Struct {\n");
		for (IMetadataColumn col : table.getListColumns()) {
			sb.append("  public ").append(JavaTypesManager.getTypeToGenerate(col.getTalendType(), col.isNullable()))
					.append(' ').append(col.getLabel()).append(";\n");
		}
		return sb.append("}\n").toString();
	}

	private static String withLineNumbers(String source) {
		StringBuilder sb = new StringBuilder();
		String[] lines = source.split("\n");
		for (int i = 0; i < lines.length; i++) {
			sb.append(String.format("%4d ", i + 1)).append(lines[i]).append('\n');
		}
		return sb.toString();
	}

	@Test
	public void testCsvLineAndSeparatedColumns() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_String", false)
				.addColumn("qty", "id_Integer", true)
				.addColumn("csv", "id_String", true);
		// code is excluded from the CSV line (default), qty is used separately and in the CSV line
		QueryJob job = createJob(schema, "csv",
				"\"select code, name, price, qty, created, active from product order by code\"", true, "qty");
		List<Object[]> out = job.run(connection);
		assertEquals(3, out.size());
		assertArrayEquals(new Object[] { "P1", 3, ";\"Say \"\"hi\"\"\";12.50;3;2019-05-24;true" }, out.get(0));
		assertArrayEquals(new Object[] { "P2", null, ";;;;;" }, out.get(1));
		// an empty string is written like null
		assertArrayEquals(new Object[] { "P3", 0, ";;100.00;0;2019-05-25;false" }, out.get(2));
		assertEquals(3, job.getGlobalMap().get("tSAPHybrisQueryToImpexCSV_1_NB_LINE"));
		assertEquals("select code, name, price, qty, created, active from product order by code",
				job.getGlobalMap().get("tSAPHybrisQueryToImpexCSV_1_QUERY"));
	}

	/**
	 * A query over several lines in the memo field.
	 */
	@Test
	public void testMultiLineQuery() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_String", false)
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select code, qty\nfrom product\nwhere code = 'P1'\"", true);
		List<Object[]> out = job.run(connection);
		assertArrayEquals(new Object[] { "P1", ";3" }, out.get(0));
	}

	@Test
	public void testClobInCsv() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_String", false)
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select code, descr from product order by code\"", true);
		List<Object[]> out = job.run(connection);
		assertEquals(";\"Long text; with separator\"", out.get(0)[1]);
		assertEquals(";", out.get(1)[1]);
	}

	@Test
	public void testLongAndDoubleInCsv() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_String", false)
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select code, stock, rate from product where code = 'P1'\"", true);
		List<Object[]> out = job.run(connection);
		assertEquals(";1234567;0.12345", out.get(0)[1]);
	}

	/**
	 * NUMERIC is written exactly, DOUBLE without exponent.
	 */
	@Test
	public void testExactNumbersInCsv() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select cast(12345678901234567890.12 as numeric(30,2)), cast(1.0E10 as double precision), cast(100 as numeric(10,0))\"", true);
		List<Object[]> out = job.run(connection);
		assertEquals(";12345678901234567890.12;10000000000;100", out.get(0)[0]);
	}

	/**
	 * A Date column of the schema which is also part of the CSV line: its pattern is the format in the CSV line.
	 */
	@Test
	public void testDatePatternFromSchema() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn(new FakeMetadataColumn("created", "id_Date").pattern("\"dd.MM.yyyy HH:mm\""))
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select code, created, cast(created as date) as created_day from product where code = 'P1'\"", true, "created");
		List<Object[]> out = job.run(connection);
		// created_day is not in the schema: default format
		assertEquals(";\"P1\";24.05.2019 10:30;2019-05-24", out.get(0)[1]);
		assertEquals(DF.parse("2019-05-24 10:30:00"), out.get(0)[0]);
	}

	/**
	 * Values of other types are quoted if they contain a separator, a quote or a line break.
	 */
	@Test
	public void testOtherTypesQuotedIfNeeded() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select json '{\\\"a\\\":\\\"x;y\\\"}', json '1'\"", true);
		List<Object[]> out = job.run(connection);
		assertEquals(";\"{\"\"a\"\":\"\"x;y\"\"}\";1", out.get(0)[0]);
	}

	/**
	 * The auto commit mode of the connection is not changed. Without auto commit the component commits at the end.
	 */
	@Test
	public void testCommitAtEndWithoutAutoCommit() throws Exception {
		try (Connection c = DriverManager.getConnection("jdbc:h2:mem:impex;DB_CLOSE_DELAY=-1");
				Connection other = DriverManager.getConnection("jdbc:h2:mem:impex;DB_CLOSE_DELAY=-1")) {
			c.setAutoCommit(false);
			try (Statement st = c.createStatement()) {
				st.execute("create table if not exists tx_test (id integer)");
				c.commit();
				st.execute("insert into tx_test values (1)"); // not committed yet
			}
			FakeMetadataTable schema = new FakeMetadataTable("schema")
					.addColumn("csv", "id_String", true);
			QueryJob job = createJob(schema, "csv", "\"select code from product\"", true);
			job.run(c);
			assertTrue("auto commit must stay off", c.getAutoCommit() == false);
			try (Statement st = other.createStatement(); java.sql.ResultSet rs = st.executeQuery("select count(*) from tx_test")) {
				rs.next();
				assertEquals("the insert is committed at the end of the query", 1, rs.getInt(1));
			}
		}
	}

	@Test
	public void testAutoCommitStaysOn() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select code from product\"", true);
		job.run(connection);
		assertTrue(connection.getAutoCommit());
	}

	/**
	 * Numbers into output columns of type String keep all digits and get no grouping.
	 */
	@Test
	public void testNumbersIntoStringColumns() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_String", false)
				.addColumn("stock", "id_String", true)
				.addColumn("rate", "id_String", true)
				.addColumn("price", "id_String", true);
		QueryJob job = createJob(schema, null, "\"select code, stock, rate, price from product where code = 'P1'\"", true);
		List<Object[]> out = job.run(connection);
		assertArrayEquals(new Object[] { "P1", "1234567", "0.12345", "12.50" }, out.get(0));
	}

	@Test
	public void testTypedOutputColumns() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_String", false)
				.addColumn("price", "id_BigDecimal", true)
				.addColumn("rate", "id_BigDecimal", true)
				.addColumn("stock", "id_Long", true)
				.addColumn(new FakeMetadataColumn("created", "id_Date").pattern("\"yyyy-MM-dd\""))
				.addColumn("active", "id_Boolean", true)
				.addColumn("flag", "id_Boolean", true);
		QueryJob job = createJob(schema, null,
				"\"select code, price, rate, stock, created, active, flag from product order by code\"", true);
		List<Object[]> out = job.run(connection);
		Object[] p1 = out.get(0);
		assertEquals(new BigDecimal("12.50"), p1[1]);
		assertEquals(new BigDecimal("0.12345"), p1[2]);
		assertEquals(1234567L, p1[3]);
		assertEquals(DF.parse("2019-05-24 10:30:00"), p1[4]);
		assertEquals(Boolean.TRUE, p1[5]);
		assertEquals("flag 't' is true", Boolean.TRUE, p1[6]);
		assertEquals("flag 'f' is false", Boolean.FALSE, out.get(2)[6]);
		assertNull(out.get(1)[1]);
	}

	/**
	 * Schema types without own conversion (Object, Byte, Character, byte[]) must generate compilable code.
	 */
	@Test
	public void testOtherSchemaTypes() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_Character", false)
				.addColumn("qty", "id_Byte", true)
				.addColumn("name", "id_Object", true)
				.addColumn("descr", "id_byte[]", true);
		QueryJob job = createJob(schema, null, "\"select 'X' as code, qty, name, cast('ab' as varbinary) as descr from product where code = 'P1'\"", true);
		List<Object[]> out = job.run(connection);
		assertEquals('X', out.get(0)[0]);
		assertEquals((byte) 3, out.get(0)[1]);
		assertEquals("Say \"hi\"", out.get(0)[2]);
		assertArrayEquals("ab".getBytes(), (byte[]) out.get(0)[3]);
	}

	@Test
	public void testNullInNotNullableColumnFails() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("code", "id_String", false)
				.addColumn("name", "id_String", false);
		QueryJob job = createJob(schema, null, "\"select code, name from product order by code\"", true);
		try {
			job.run(connection);
			fail("null in not nullable column name must fail");
		} catch (Exception e) {
			assertTrue(e.getMessage(), e.getMessage().contains("name"));
			assertTrue(String.valueOf(job.getGlobalMap().get("tSAPHybrisQueryToImpexCSV_1_ERROR_MESSAGE")).contains("name"));
		}
	}

	@Test
	public void testQueryErrorContainsQuery() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select unknown_column from product\"", true);
		try {
			job.run(connection);
			fail("invalid query must fail");
		} catch (Exception e) {
			assertTrue(e.getMessage(), e.getMessage().contains("select unknown_column from product"));
			assertTrue(job.getGlobalMap().get("tSAPHybrisQueryToImpexCSV_1_ERROR_MESSAGE") != null);
		}
	}

	@Test
	public void testWithoutOutputFlow() throws Exception {
		FakeMetadataTable schema = new FakeMetadataTable("schema")
				.addColumn("csv", "id_String", true);
		QueryJob job = createJob(schema, "csv", "\"select code from product\"", false);
		job.run(connection);
		assertEquals(0, job.getGlobalMap().get("tSAPHybrisQueryToImpexCSV_1_NB_LINE"));
	}

}

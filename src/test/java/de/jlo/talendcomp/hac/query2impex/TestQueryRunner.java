package de.jlo.talendcomp.hac.query2impex;

import static org.junit.Assert.assertEquals;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.sql.Types;

import org.junit.Test;

/**
 * Tests of QueryRunner and TypeUtil with type names of databases the H2 tests cannot show
 * (Oracle and SAP HANA name their CLOB types CLOB and NCLOB).
 */
public class TestQueryRunner {

	/**
	 * A connection with one result row: column name, type name, JDBC type and value.
	 */
	private static Connection connectionWithOneRow(String[] names, String[] typeNames, int[] sqlTypes, Object[] values) {
		ResultSetMetaData md = proxy(ResultSetMetaData.class, (method, args) -> {
			switch (method) {
			case "getColumnCount": return names.length;
			case "getColumnLabel":
			case "getColumnName": return names[(Integer) args[0] - 1];
			case "getColumnTypeName": return typeNames[(Integer) args[0] - 1];
			case "getColumnType": return sqlTypes[(Integer) args[0] - 1];
			default: return null;
			}
		});
		int[] row = { 0 };
		ResultSet rs = proxy(ResultSet.class, (method, args) -> {
			switch (method) {
			case "getMetaData": return md;
			case "next": return ++row[0] == 1;
			case "getObject":
				if (args[0] instanceof Integer) {
					return values[(Integer) args[0] - 1];
				}
				for (int i = 0; i < names.length; i++) {
					if (names[i].equalsIgnoreCase((String) args[0])) {
						return values[i];
					}
				}
				throw new java.sql.SQLException("column not found: " + args[0]);
			case "getBoolean": return Boolean.TRUE.equals(values[(Integer) args[0] - 1]);
			case "getDouble": return ((Number) values[(Integer) args[0] - 1]).doubleValue();
			case "getBigDecimal": return (BigDecimal) values[(Integer) args[0] - 1];
			case "getString": {
				Object v = values[(Integer) args[0] - 1];
				if (v instanceof Clob) {
					Clob c = (Clob) v;
					return c.getSubString(1, (int) c.length());
				}
				return v != null ? v.toString() : null;
			}
			default: return null;
			}
		});
		Statement st = proxy(Statement.class, (method, args) -> "executeQuery".equals(method) ? rs : null);
		return proxy(Connection.class, (method, args) -> {
			switch (method) {
			case "createStatement": return st;
			case "isClosed": return false;
			default: return null;
			}
		});
	}

	private interface Handler {
		Object invoke(String method, Object[] args) throws Exception;
	}

	@SuppressWarnings("unchecked")
	private static <T> T proxy(Class<T> type, Handler handler) {
		return (T) Proxy.newProxyInstance(TestQueryRunner.class.getClassLoader(), new Class<?>[] { type },
				(p, m, args) -> handler.invoke(m.getName(), args));
	}

	private static Clob clob(String text) {
		return proxy(Clob.class, (method, args) -> {
			switch (method) {
			case "length": return (long) text.length();
			case "getSubString": return text.substring((int) (long) (Long) args[0] - 1);
			case "toString": return "oracle.sql.CLOB@1a2b3c";
			default: return null;
			}
		});
	}

	@Test
	public void testOracleClobAndNClobAreText() throws Exception {
		Connection conn = connectionWithOneRow(
				new String[] { "CODE", "DESCR", "DESCR_N" },
				new String[] { "VARCHAR2", "CLOB", "NCLOB" },
				new int[] { Types.VARCHAR, Types.CLOB, Types.NCLOB },
				new Object[] { "P1", clob("text; with \"quote\""), clob("n-text") });
		QueryRunner r = new QueryRunner();
		r.setConnection(conn);
		r.executeQuery("select code, descr, descr_n from product");
		r.next();
		assertEquals(";\"P1\";\"text; with \"\"quote\"\"\";\"n-text\"", r.getCSVLine());
	}

	/**
	 * The JDBC type decides (NUMBER is NUMERIC), the type name is used if the JDBC type is unknown.
	 */
	@Test
	public void testTypeNameFallback() throws Exception {
		Connection conn = connectionWithOneRow(
				new String[] { "ID", "FLAG" },
				new String[] { "NUMBER", "BOOL" },
				new int[] { Types.NUMERIC, Types.OTHER },
				new Object[] { new BigDecimal("5"), Boolean.TRUE });
		QueryRunner r = new QueryRunner();
		r.setConnection(conn);
		r.executeQuery("select id, flag from t");
		r.next();
		// FLAG: the JDBC type OTHER is unknown, the type name BOOL makes it a boolean
		assertEquals(";5;true", r.getCSVLine());
	}

	@Test
	public void testBooleanFromText() throws Exception {
		TypeUtil tu = new TypeUtil();
		assertEquals(Boolean.TRUE, tu.convertToBoolean("t", null));
		assertEquals(Boolean.FALSE, tu.convertToBoolean("f", null));
	}

	@Test
	public void testNumbersToString() throws Exception {
		TypeUtil tu = new TypeUtil();
		assertEquals("1234567", tu.convertToString(1234567L, null));
		assertEquals("0.12345", tu.convertToString(0.12345d, null));
		assertEquals("10000000000", tu.convertToString(1.0E10d, null));
		assertEquals("12.50", tu.convertToString(new BigDecimal("12.50"), null));
	}

	@Test
	public void testNumbersToBigDecimal() throws Exception {
		TypeUtil tu = new TypeUtil();
		assertEquals(new BigDecimal("0.1"), tu.convertToBigDecimal(0.1d, null));
		assertEquals(new BigDecimal("18446744073709551615"), tu.convertToBigDecimal(new java.math.BigInteger("18446744073709551615"), null));
	}

}

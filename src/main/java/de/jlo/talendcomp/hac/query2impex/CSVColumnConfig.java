package de.jlo.talendcomp.hac.query2impex;

public class CSVColumnConfig {

	private String columnName = null;
	private int position = 0;
	private String type = null;
	private BasicDataType basicType = null; 
	private boolean exactDecimal = false;
	private boolean timeOnly = false;
	
	public String getColumnName() {
		return columnName;
	}
	public void setColumnName(String columnName) {
		this.columnName = columnName;
	}
	public int getPosition() {
		return position;
	}
	public void setPosition(int position) {
		this.position = position;
	}
	public String getDBType() {
		return type;
	}
	public void setDBType(String type) {
		this.type = type;
		basicType = BasicDataType.getBasicTypeObjectByName(type);
	}
	
	/**
	 * Sets the type of the result column. The JDBC type decides, the type name of the database is only
	 * used if the JDBC type is unknown.
	 * @param type the type name of the database (ResultSetMetaData.getColumnTypeName)
	 * @param sqlType the JDBC type (ResultSetMetaData.getColumnType, java.sql.Types)
	 */
	public void setDBType(String type, int sqlType) {
		this.type = type;
		basicType = BasicDataType.getBasicTypeByTypeObjects(sqlType);
		if (basicType == BasicDataType.UNKNOWN && type != null) {
			basicType = BasicDataType.getBasicTypeObjectByName(type);
			String name = type.toUpperCase();
			exactDecimal = basicType == BasicDataType.DOUBLE && (name.contains("NUM") || name.contains("DEC"));
			timeOnly = basicType == BasicDataType.DATE && name.equals("TIME");
		} else {
			exactDecimal = sqlType == java.sql.Types.NUMERIC || sqlType == java.sql.Types.DECIMAL;
			timeOnly = sqlType == java.sql.Types.TIME || sqlType == java.sql.Types.TIME_WITH_TIMEZONE;
		}
	}
	
	/**
	 * @return true for NUMERIC and DECIMAL: the value is read as BigDecimal and written exactly
	 */
	public boolean isExactDecimal() {
		return exactDecimal;
	}
	
	/**
	 * @return true for TIME columns: read with getTime instead of getTimestamp
	 */
	public boolean isTimeOnly() {
		return timeOnly;
	}
	
	/**
	 * @return true for text and CLOB columns, they are written in double quotes
	 */
	public boolean isString() {
		return basicType == BasicDataType.CHARACTER || basicType == BasicDataType.CLOB;
	}

	public boolean isDouble() {
		return basicType == BasicDataType.DOUBLE;
	}

	public boolean isInteger() {
		return basicType == BasicDataType.INTEGER;
	}

	public boolean isLong() {
		return basicType == BasicDataType.LONG;
	}

	public boolean isBoolean() {
		return basicType == BasicDataType.BOOLEAN;
	}

	public boolean isDate() {
		return basicType == BasicDataType.DATE;
	}

	@Override
	public boolean equals(Object o) {
		if (o instanceof CSVColumnConfig) {
			return ((CSVColumnConfig) o).columnName.equalsIgnoreCase(columnName);
		} else if (o instanceof String) {
			return ((String) o).equalsIgnoreCase(columnName);
		}
		return false;
	}
	
	@Override
	public int hashCode() {
		return columnName.hashCode();
	}
	
	@Override
	public String toString() {
		return "column=" + columnName + " position=" +position + " db-type=" + type + " basic-type=" + basicType;
	}

}

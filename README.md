# Talend component tSAPHybrisQueryToImpexCSV

Runs any SQL query and turns every result row into a data line in the CSV format of SAP Hybris (SAP Commerce) Impex files. All result columns become part of the CSV line, except the columns configured as excluded; these can be delivered separately in the output flow, for example as keys.

![Example job](doc/tSAPHybrisQueryToImpexCSV_job_design.png)

## Documentation

- [tSAPHybrisQueryToImpexCSV](doc/tSAPHybrisQueryToImpexCSV.md): settings, CSV format, type conversion, scenario

## Compatibility

The component works with Talend Studio and with [Talaxie](https://talaxie.github.io/) ([talaxie.deilink.fr](https://talaxie.deilink.fr)), the open source alternative to Talend Studio.
Since version 2.0 the component is built for Java 17 and therefore needs a Studio and job runtime with Java 17 (Talend 8 or Talaxie).

Please download the component ONLY from the Releases section on the right side of this overview page.

## Build and tests

```bash
mvn clean install       # test, assemble the component into target/components
```

- `TestQueryRunner`: the runtime library, also with the type names of Oracle and SAP HANA.
- `TestTemplates`: translates and compiles the javajet templates and generates them with the default settings ([mock-talend-javajet](https://github.com/jlolling/mock-talend-javajet)).
- `TestTemplatesGenerated`: generates the job code from the real templates, compiles it and runs it against an in-memory H2 database.

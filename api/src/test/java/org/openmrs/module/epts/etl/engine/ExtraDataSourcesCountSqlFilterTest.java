package org.openmrs.module.epts.etl.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.QueryDataSourceConfig;
import org.openmrs.module.epts.etl.conf.types.ExtraDataSourcesCountMode;

public class ExtraDataSourcesCountSqlFilterTest {

	@Test
	public void shouldReplaceParametersWithMainSourceColumns() {
		String condition = ExtraDataSourcesCountSqlFilter.translateQueryDataSource(
				query("select d.uuid from dst.person d where d.uuid = @uuid and d.person_id > @person_id;"),
				primary("person_1", "uuid", "person_id"));

		assertEquals(
				"EXISTS (select d.uuid from dst.person d where d.uuid = person_1.uuid and d.person_id > person_1.person_id)",
				condition);
	}

	@Test
	public void shouldNotTranslateWhenParameterIsNotAFieldOfTheMainSource() {
		assertNull(ExtraDataSourcesCountSqlFilter.translateQueryDataSource(
				query("select 1 from x where x.a = @src_name_count"), primary("person_1", "uuid")));
	}

	@Test
	public void shouldNotTranslateWhenQueryUsesTheMainSourceAlias() {
		assertNull(ExtraDataSourcesCountSqlFilter.translateQueryDataSource(
				query("select 1 from person person_1 where person_1.uuid = @uuid"), primary("person_1", "uuid")));
	}

	@Test
	public void shouldExtractServerFromJdbcUrl() {
		assertEquals("192.168.0.105:3320", ExtraDataSourcesCountSqlFilter
				.extractServer("jdbc:mysql://192.168.0.105:3320/openmrs?autoReconnect=true"));
		assertEquals("localhost:3306",
				ExtraDataSourcesCountSqlFilter.extractServer("jdbc:mysql://localhost:3306?useSSL=false"));
		assertNull(ExtraDataSourcesCountSqlFilter.extractServer(null));
	}

	@Test
	public void shouldResolveItemModeOverOperationMode() {
		assertEquals(ExtraDataSourcesCountMode.IGNORE, ExtraDataSourcesCountMode.resolve(null, null));
		assertEquals(ExtraDataSourcesCountMode.SQL,
				ExtraDataSourcesCountMode.resolve(null, ExtraDataSourcesCountMode.SQL));
		assertEquals(ExtraDataSourcesCountMode.EVALUATE,
				ExtraDataSourcesCountMode.resolve(ExtraDataSourcesCountMode.EVALUATE, ExtraDataSourcesCountMode.SQL));
	}

	private static JdbcTablePrimaryDataSourceConfiguration primary(String alias, String... fields) {
		List<String> fieldList = Arrays.asList(fields);

		return new JdbcTablePrimaryDataSourceConfiguration() {

			@Override
			public String getTableAlias() {
				return alias;
			}

			@Override
			public Boolean containsField(String fieldName) {
				return fieldList.contains(fieldName);
			}
		};
	}

	private static QueryDataSourceConfig query(String sql) {
		QueryDataSourceConfig ds = new QueryDataSourceConfig();

		ds.setQuery(sql);
		return ds;
	}
}

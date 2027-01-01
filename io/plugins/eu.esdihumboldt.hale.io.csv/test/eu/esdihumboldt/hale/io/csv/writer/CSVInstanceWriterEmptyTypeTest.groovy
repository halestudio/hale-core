/*
 * Copyright (c) 2026 wetransform GmbH
 *
 * All rights reserved. This program and the accompanying materials are made
 * available under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the License,
 * or (at your option) any later version.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this distribution. If not, see <http://www.gnu.org/licenses/>.
 */
package eu.esdihumboldt.hale.io.csv.writer

import static org.junit.Assert.*

import org.junit.After
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import au.com.bytecode.opencsv.CSVReader
import eu.esdihumboldt.hale.common.core.HalePlatform
import eu.esdihumboldt.hale.common.core.io.Value
import eu.esdihumboldt.hale.common.core.io.report.IOReport
import eu.esdihumboldt.hale.common.core.io.supplier.ByteArrayOutputStreamSupplier
import eu.esdihumboldt.hale.common.instance.groovy.InstanceBuilder
import eu.esdihumboldt.hale.common.instance.model.DataSet
import eu.esdihumboldt.hale.common.instance.model.InstanceCollection
import eu.esdihumboldt.hale.common.instance.store.InstanceStoreWriter
import eu.esdihumboldt.hale.common.instance.store.sqlite.SqliteInstanceStore
import eu.esdihumboldt.hale.common.schema.groovy.SchemaBuilder
import eu.esdihumboldt.hale.common.schema.model.Schema
import eu.esdihumboldt.hale.common.schema.model.impl.DefaultSchemaSpace
import eu.esdihumboldt.hale.common.test.TestUtil
import eu.esdihumboldt.hale.io.csv.InstanceTableIOConstants
import eu.esdihumboldt.hale.io.csv.reader.internal.CSVSchemaReader
import eu.esdihumboldt.hale.io.csv.writer.internal.CSVInstanceWriter
import eu.esdihumboldt.util.test.AbstractPlatformTest

/**
 * CSV export of types without instances from the SQLite instance store, where
 * selecting a type that was never stored yields an empty collection via
 * fan-out (ING-5592).
 */
class CSVInstanceWriterEmptyTypeTest extends AbstractPlatformTest {

	@Rule
	public TemporaryFolder tmpFolder = new TemporaryFolder()

	Schema schema
	SqliteInstanceStore store
	InstanceCollection instances

	@BeforeClass
	static void waitForServices() {
		TestUtil.startConversionService()
	}

	@Before
	void setUp() {
		schema = new SchemaBuilder().schema {
			TypeA {
				name(String)
				number(Integer)
			}
			TypeB {
				label(String)
				amount(Double)
			}
		}

		// only instances of TypeA are stored, TypeB never is
		store = new SqliteInstanceStore(DataSet.TRANSFORMED, tmpFolder.newFolder('store').toPath())
		InstanceStoreWriter writer = store.openWriter()
		def builder = new InstanceBuilder(types: schema)
		writer.add(builder.TypeA {
			name('a1')
			number(1)
		})
		writer.add(builder.TypeA {
			name('a2')
			number(2)
		})
		writer.close()

		instances = store.getInstances(schema)
	}

	@After
	void tearDown() {
		store.close()
	}

	@Test
	void testEmptyTypeWritesNothing() {
		ByteArrayOutputStream out = export('TypeB')

		assertEquals('Empty type must not produce output', 0, out.size())
	}

	@Test
	void testPopulatedTypeUnchanged() {
		ByteArrayOutputStream out = export('TypeA')

		List<String[]> lines = new CSVReader(new StringReader(out.toString('UTF-8'))).readAll()
		assertEquals(3, lines.size())
		assertEquals(['name', 'number'], lines[0] as List)
		assertEquals('a1', lines[1][0])
		assertEquals('a2', lines[2][0])
	}

	private ByteArrayOutputStream export(String exportType) {
		CSVInstanceWriter writer = new CSVInstanceWriter()
		writer.setParameter(InstanceTableIOConstants.USE_SCHEMA, Value.of(true))
		writer.setParameter(InstanceTableIOConstants.SOLVE_NESTED_PROPERTIES, Value.of(false))
		writer.setParameter(CSVSchemaReader.PARAM_SEPARATOR, Value.of(','))
		writer.setParameter(CSVSchemaReader.PARAM_QUOTE, Value.of('"'))
		writer.setParameter(CSVSchemaReader.PARAM_ESCAPE, Value.of('\\'))
		writer.setParameter(InstanceTableIOConstants.EXPORT_TYPE, Value.of(exportType))

		writer.setInstances(instances)
		DefaultSchemaSpace ss = new DefaultSchemaSpace()
		ss.addSchema(schema)
		writer.setTargetSchema(ss)

		ByteArrayOutputStream out = new ByteArrayOutputStream()
		writer.setTarget(new ByteArrayOutputStreamSupplier(out))
		writer.setContentType(HalePlatform.contentTypeManager.getContentType('eu.esdihumboldt.hale.io.csv'))

		IOReport report = writer.execute(null)
		assertTrue('Export failed', report.isSuccess())
		out
	}
}

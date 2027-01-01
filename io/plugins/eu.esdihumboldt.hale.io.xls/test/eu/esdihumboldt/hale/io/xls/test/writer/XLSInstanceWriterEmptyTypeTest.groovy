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
package eu.esdihumboldt.hale.io.xls.test.writer

import static org.junit.Assert.*

import org.apache.poi.ss.usermodel.Sheet
import org.apache.poi.ss.usermodel.Workbook
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.junit.After
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import eu.esdihumboldt.hale.common.core.HalePlatform
import eu.esdihumboldt.hale.common.core.io.Value
import eu.esdihumboldt.hale.common.core.io.report.IOReport
import eu.esdihumboldt.hale.common.core.io.supplier.FileIOSupplier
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
import eu.esdihumboldt.hale.io.xls.writer.XLSInstanceWriter
import eu.esdihumboldt.util.test.AbstractPlatformTest

/**
 * Excel export of types without instances from the SQLite instance store,
 * where selecting a type that was never stored yields an empty collection via
 * fan-out (ING-5592).
 */
class XLSInstanceWriterEmptyTypeTest extends AbstractPlatformTest {

	private static final String XLS = 'eu.esdihumboldt.hale.io.xls.xls'
	private static final String XLSX = 'eu.esdihumboldt.hale.io.xls.xlsx'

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
	void testEmptyTypeSheetXls() {
		checkEmptyTypeSheet(XLS)
	}

	@Test
	void testEmptyTypeSheetXlsx() {
		checkEmptyTypeSheet(XLSX)
	}

	@Test
	void testEmptyTypeIgnoredXls() {
		checkEmptyTypeIgnored(XLS)
	}

	@Test
	void testEmptyTypeIgnoredXlsx() {
		checkEmptyTypeIgnored(XLSX)
	}

	@Test
	void testEmptyAndPopulatedTypeXls() {
		checkEmptyAndPopulatedType(XLS)
	}

	@Test
	void testEmptyAndPopulatedTypeXlsx() {
		checkEmptyAndPopulatedType(XLSX)
	}

	private void checkEmptyTypeSheet(String contentTypeId) {
		Workbook wb = export(contentTypeId, 'TypeB', false)

		assertEquals(1, wb.numberOfSheets)
		checkEmptyTypeBSheet(wb.getSheet('TypeB'))
	}

	private void checkEmptyTypeIgnored(String contentTypeId) {
		Workbook wb = export(contentTypeId, 'TypeB,TypeA', true)

		assertEquals(1, wb.numberOfSheets)
		assertEquals('TypeA', wb.getSheetAt(0).sheetName)
	}

	private void checkEmptyAndPopulatedType(String contentTypeId) {
		Workbook wb = export(contentTypeId, 'TypeB,TypeA', false)

		assertEquals(2, wb.numberOfSheets)
		checkEmptyTypeBSheet(wb.getSheet('TypeB'))

		Sheet sheetA = wb.getSheet('TypeA')
		assertNotNull('No sheet for TypeA', sheetA)
		assertEquals(['name', 'number'], rowValues(sheetA, 0))
		assertEquals(2, sheetA.lastRowNum)
		assertEquals('a1', sheetA.getRow(1).getCell(0).stringCellValue)
		assertEquals('a2', sheetA.getRow(2).getCell(0).stringCellValue)
	}

	private void checkEmptyTypeBSheet(Sheet sheet) {
		assertNotNull('No sheet for TypeB', sheet)
		assertEquals(['label', 'amount'], rowValues(sheet, 0))
		assertEquals('Empty type must not have data rows', 0, sheet.lastRowNum)
	}

	private List<String> rowValues(Sheet sheet, int rowIndex) {
		sheet.getRow(rowIndex).collect { it.stringCellValue }
	}

	private Workbook export(String contentTypeId, String exportTypes, boolean ignoreEmpty) {
		XLSInstanceWriter writer = new XLSInstanceWriter()
		writer.setParameter(InstanceTableIOConstants.SOLVE_NESTED_PROPERTIES, Value.of(false))
		writer.setParameter(InstanceTableIOConstants.USE_SCHEMA, Value.of(true))
		writer.setParameter(InstanceTableIOConstants.EXPORT_IGNORE_EMPTY_FEATURETYPES,
				Value.of(ignoreEmpty))
		writer.setParameter(InstanceTableIOConstants.EXPORT_TYPE, Value.of(exportTypes))

		String extension = contentTypeId == XLSX ? 'xlsx' : 'xls'
		File file = tmpFolder.newFile("export.$extension")

		writer.setInstances(instances)
		DefaultSchemaSpace ss = new DefaultSchemaSpace()
		ss.addSchema(schema)
		writer.setTargetSchema(ss)
		writer.setTarget(new FileIOSupplier(file))
		writer.setContentType(HalePlatform.contentTypeManager.getContentType(contentTypeId))

		IOReport report = writer.execute(null)
		assertTrue('Export failed', report.isSuccess())

		WorkbookFactory.create(file)
	}
}

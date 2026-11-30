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
package eu.esdihumboldt.cst.functions.groovy

import static org.junit.Assert.*

import javax.xml.namespace.QName

import org.junit.Test

import eu.esdihumboldt.cst.functions.groovy.internal.InstanceAccessorArrayList
import eu.esdihumboldt.hale.common.core.report.SimpleLog
import eu.esdihumboldt.hale.common.instance.groovy.InstanceBuilder
import eu.esdihumboldt.hale.common.instance.model.Instance
import eu.esdihumboldt.hale.common.instance.model.impl.DefaultInstance
import eu.esdihumboldt.hale.common.schema.groovy.SchemaBuilder
import eu.esdihumboldt.hale.common.schema.model.TypeDefinition
import eu.esdihumboldt.util.groovy.sandbox.DefaultGroovyService
import eu.esdihumboldt.util.groovy.sandbox.GroovyService
import eu.esdihumboldt.util.test.AbstractPlatformTest

/**
 * Runs scripts through {@link GroovyTransformation#evaluate} to check how the
 * script result is used as value of the target instance.
 *
 * ING-5512
 */
class GroovyTransformationEvaluateTest extends AbstractPlatformTest {

	private final List<String> warnings = []

	private final SimpleLog log = new SimpleLog() {

		@Override
		void warn(String message, Throwable e) {
			warnings << message
		}

		@Override
		void error(String message, Throwable e) {
		}

		@Override
		void info(String message, Throwable e) {
		}
	}

	private TypeDefinition targetType() {
		def schema = new SchemaBuilder().schema {
			Target {
				name(String)
			}
		}
		schema.getType(new QName('Target'))
	}

	private Instance run(String scriptText) {
		GroovyService service = new DefaultGroovyService()
		service.restrictionActive = false

		InstanceAccessorArrayList<Object> sources = new InstanceAccessorArrayList<>()
		sources << new DefaultInstance(null, null)
		sources << new DefaultInstance(null, null)

		Binding binding = new Binding()
		binding.setVariable('sources', sources)
		def script = service.parseScript(scriptText, binding)

		(Instance) GroovyTransformation.evaluate(script, new InstanceBuilder(false), targetType(),
				service, log)
	}

	@Test
	void sourceInstancesFromEachAreNotUsedAsValue() {
		Instance result = run('''
			_target = { name('test') }
			sources.each { }
		''')

		assertEquals('test', result.getProperty(new QName('name'))[0])
		assertNull(result.value)
		assertEquals(1, warnings.size())
	}

	@Test
	void simpleScriptResultIsUsedAsValue() {
		Instance result = run('''
			_target = { name('test') }
			'value'
		''')

		assertEquals('value', result.value)
		assertTrue(warnings.empty)
	}
}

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
package eu.esdihumboldt.hale.common.instance.model.ext.helper;

import static org.junit.Assert.assertFalse;

import java.util.NoSuchElementException;

import org.junit.Test;

import eu.esdihumboldt.hale.common.instance.model.Instance;
import eu.esdihumboldt.hale.common.instance.model.ResourceIterator;

/**
 * Tests that {@link EmptyInstanceCollection} honours the iterator contract.
 */
public class EmptyInstanceCollectionTest {

	/**
	 * The iterator of the empty collection has no elements.
	 */
	@Test
	public void testHasNextIsFalse() {
		try (ResourceIterator<Instance> it = EmptyInstanceCollection.INSTANCE.iterator()) {
			assertFalse(it.hasNext());
		}
	}

	/**
	 * Calling next on the exhausted iterator throws, as required by
	 * {@link java.util.Iterator#next()}.
	 */
	@Test(expected = NoSuchElementException.class)
	public void testNextThrows() {
		try (ResourceIterator<Instance> it = EmptyInstanceCollection.INSTANCE.iterator()) {
			it.next();
		}
	}

}

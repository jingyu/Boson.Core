/*
 * Copyright (c) 2023 -      bosonnetwork.io
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package io.bosonnetwork.identifier;

import static java.text.Normalizer.Form.NFC;

import java.net.InetAddress;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TimeZone;

import io.bosonnetwork.Id;
import io.bosonnetwork.Identity;
import io.bosonnetwork.json.internal.DateFormat;

/**
 * Base class for all Boson identity object builders.
 * <p>
 * Provides common utilities for building Boson objects such as Credentials,
 * Verifiable Presentations (Vouches), and DID Documents. Key features include:
 * <ul>
 *   <li>Storing the {@link Identity} of the builder's subject.</li>
 *   <li>Trimming milliseconds from {@link Date} values in UTC for consistency.</li>
 *   <li>Normalizing strings and nested structures (maps, lists, arrays) using NFC.</li>
 * </ul>
 *
 * @param <T> The type of object being built by the subclass.
 */
public abstract class BosonIdentityObjectBuilder<T> {
	private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
	/** The identity of the object subject, used for signing and identification. */
	protected final Identity identity;

	/**
	 * Constructs a new BosonIdentityObjectBuilder for the given subject identity.
	 *
	 * @param identity the subject identity
	 */
	protected BosonIdentityObjectBuilder(Identity identity) {
		this.identity = identity;
	}

	/**
	 * Returns a new {@link Date} with milliseconds set to zero in UTC.
	 * <p>
	 * Useful for normalizing timestamps to second precision.
	 *
	 * @param date the original Date
	 * @return a new Date with milliseconds trimmed
	 */
	protected Date trimMillis(Date date) {
		Calendar cal = Calendar.getInstance(UTC, Locale.ROOT);
		cal.setTime(date);
		cal.set(Calendar.MILLISECOND, 0);
		return cal.getTime();
	}

	/**
	 * Returns the current UTC time with milliseconds trimmed.
	 *
	 * @return the current UTC Date with zeroed milliseconds
	 */
	protected Date now() {
		Calendar cal = Calendar.getInstance(UTC, Locale.ROOT);
		cal.set(Calendar.MILLISECOND, 0);
		return cal.getTime();
	}

	/**
	 * Normalizes a string using Unicode NFC form.
	 *
	 * @param value the string to normalize
	 * @return the NFC-normalized string
	 */
	protected String normalize(String value) {
		return Normalizer.normalize(value, NFC);
	}

	/**
	 * Recursively normalizes a map of string keys to claim or property values.
	 *
	 * @param map the map to normalize
	 * @return a new map with NFC-normalized keys and normalized values
	 */
	protected Map<String, Object> normalize(Map<String, Object> map) {
		Map<String, Object> normalized = new LinkedHashMap<>(map.size());
		for (Map.Entry<String, Object> entry : map.entrySet())
			normalized.put(normalize(entry.getKey()), normalize(entry.getValue()));

		return normalized;
	}

	/**
	 * Recursively normalizes a claim or service-property value.
	 * <p>
	 * Normalizes {@link String} values using NFC form, converts untyped Boson/Java
	 * values ({@link Id}, {@link Date}, {@link InetAddress}) into their canonical
	 * text representations so JSON signing and CBOR transport stay consistent across
	 * round-trips, and recursively normalizes {@link Map}, {@link List}, and
	 * {@code Object[]} containers. Raw {@code byte[]} values are preserved as-is
	 * (binary in CBOR, URL-safe Base64 without padding in JSON).
	 *
	 * @param value the value to normalize
	 * @return the normalized value
	 */
	protected Object normalize(Object value) {
		if (value instanceof String s)
			return Normalizer.normalize(s, NFC);

		if (value instanceof Id id)
			return id.toBase58String();

		if (value instanceof Date date)
			return DateFormat.getDefault().format(date);

		if (value instanceof InetAddress addr)
			return addr.getHostAddress();

		if (value instanceof Map<?, ?> rawMap) {
			Map<Object, Object> map = new LinkedHashMap<>(rawMap.size());
			for (Map.Entry<?, ?> entry : rawMap.entrySet())
				map.put(normalize(entry.getKey()), normalize(entry.getValue()));

			return map;
		}

		if (value instanceof List<?> rawList) {
			List<Object> list = new ArrayList<>(rawList.size());
			for (Object o : rawList)
				list.add(normalize(o));

			return list;
		}

		if (value instanceof Object[] rawArray) {
			Object[] array = new Object[rawArray.length];
			for (int i = 0; i < array.length; i++)
				array[i] = normalize(rawArray[i]);

			return array;
		}

		return value;
	}

	/**
	 * Normalizes the given subject ID into a valid {@code DIDURL}, ensuring compliance
	 * with the required format and constraints.
	 * <p>
	 * If the ID is not in the expected DID scheme format, it creates a {@code DIDURL}
	 * using the provided subject and the raw ID string. If the ID is in the correct
	 * format, it verifies that the subject part matches the provided subject and that
	 * a fragment is included. Fails with an exception if these validations are not satisfied.
	 *
	 * @param subject the {@code Id} of the subject to which the ID should be related
	 * @param id a raw string representing the ID to be normalized
	 * @return the normalized {@code DIDURL} instance
	 * @throws IllegalStateException if the ID is null, empty, invalid, or fails validation
	 */
	protected DIDURL normalizeSubjectId(Id subject, String id) {
		Objects.requireNonNull(subject, "subject must not be null");
		Objects.requireNonNull(id, "id must not be null");
		if (id.isEmpty())
			throw new IllegalStateException("id must not be empty");

		if (!id.startsWith(DIDConstants.DID_SCHEME + ":"))
			return new DIDURL(subject, null, null, id);

		DIDURL idUrl = DIDURL.create(id);
		if (!Objects.equals(idUrl.getId(), subject))
			throw new IllegalStateException("id DID URL subject part must be DID "
					+ subject.toDIDString() + ": " + id);

		if (idUrl.getFragment() == null)
			throw new IllegalStateException("id DID URL must include a fragment: " + id);

		return idUrl;
	}

	/**
	 * Constructs the final object.
	 *
	 * @return the built object of type {@code T}
	 */
	public abstract T build();
}
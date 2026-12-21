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
	 * Validates and recursively normalizes a map of string keys to claim or property values.
	 *
	 * @param map the map to validate and normalize
	 * @return a new {@link LinkedHashMap} with NFC-normalized keys and normalized values
	 * @throws IllegalArgumentException if any key is null or any value has an unsupported type
	 */
	protected Map<String, Object> normalize(Map<String, Object> map) {
		Map<String, Object> normalized = new LinkedHashMap<>(map.size());
		for (Map.Entry<String, Object> entry : map.entrySet()) {
			String key = entry.getKey();
			if (key == null)
				throw new IllegalArgumentException("Claim/property key must not be null");

			normalized.put(normalize(key), normalize(entry.getValue()));
		}

		return normalized;
	}

	/**
	 * Validates and recursively normalizes a claim or service-property value.
	 * <p>
	 * Only explicit, non-null, cross-language-canonical JSON value types are accepted:
	 * <ul>
	 *   <li>{@link String} (normalized to Unicode NFC)</li>
	 *   <li>{@link Boolean}</li>
	 *   <li>64-bit signed integers ({@link Byte}, {@link Short}, {@link Integer}, {@link Long})</li>
	 *   <li>{@link List} and {@code Object[]} (recursively normalized into a {@link List})</li>
	 *   <li>{@link Map} with non-null {@link String} keys (recursively normalized into a
	 *       {@link LinkedHashMap} with NFC-normalized keys to preserve entry order)</li>
	 * </ul>
	 * Floating-point numbers, arbitrary-precision numbers, binary {@code byte[]}, {@code null}, and
	 * domain objects (such as {@link Id}, {@link Date}, or {@link java.net.InetAddress}) are rejected
	 * so that UTF-8 JSON signing and CBOR transport remain deterministic across implementations
	 * without hidden type conversions. Callers should format those values explicitly as strings.
	 *
	 * @param value the value to validate and normalize
	 * @return the normalized value
	 * @throws IllegalArgumentException if {@code value} (or any nested key or element) is null or has an unsupported type
	 */
	protected Object normalize(Object value) {
		if (value == null)
			throw new IllegalArgumentException("Claim/property value must not be null");

		if (value instanceof String s)
			return Normalizer.normalize(s, NFC);

		if (value instanceof Boolean || value instanceof Byte || value instanceof Short
				|| value instanceof Integer || value instanceof Long)
			return value;

		if (value instanceof Map<?, ?> rawMap) {
			Map<String, Object> map = new LinkedHashMap<>(rawMap.size());
			for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
				Object rawKey = entry.getKey();
				if (!(rawKey instanceof String key))
					throw new IllegalArgumentException("Claim/property object keys must be strings, got: "
							+ (rawKey == null ? "null" : rawKey.getClass().getName()));

				map.put(normalize(key), normalize(entry.getValue()));
			}

			return map;
		}

		if (value instanceof List<?> rawList) {
			List<Object> list = new ArrayList<>(rawList.size());
			for (Object o : rawList)
				list.add(normalize(o));

			return list;
		}

		if (value instanceof Object[] rawArray) {
			List<Object> list = new ArrayList<>(rawArray.length);
			for (Object o : rawArray)
				list.add(normalize(o));

			return list;
		}

		throw new IllegalArgumentException("Unsupported claim/property value type: " + value.getClass().getName()
				+ " (allowed: String, Boolean, Byte/Short/Integer/Long, List, Map<String, Object>)");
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
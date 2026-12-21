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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.bosonnetwork.BeforeValidPeriodException;
import io.bosonnetwork.ExpiredException;
import io.bosonnetwork.Id;
import io.bosonnetwork.InvalidSignatureException;
import io.bosonnetwork.crypto.CryptoIdentity;
import io.bosonnetwork.crypto.Signature;
import io.bosonnetwork.utils.Hex;

public class CredentialTests {
	private static final long DAY = 24 * 60 * 60 * 1000;

	@Test
	void simpleTest() {
		var issuer = new CryptoIdentity();

		var cred = new CredentialBuilder(issuer)
				.id("profile")
				.claim("name", "John Doe")
				.claim("email", "cV9dX@example.com")
				.build();

		System.out.println(cred);
		System.out.println(cred.toPrettyString());
		System.out.println(Hex.encode(cred.toBytes()));

		assertEquals("profile", cred.getId());
		assertEquals(0, cred.getTypes().size());
		assertEquals(issuer.getId(), cred.getIssuer());
		assertEquals(issuer.getId(), cred.getSubject().getId());
		assertEquals(2, cred.getSubject().getClaims().size());

		assertTrue(cred.selfIssued());
		assertTrue(cred.isValid());
		assertTrue(cred.isGenuine());
		assertDoesNotThrow(cred::validate);

		var json = cred.toString();
		var cred2 = Credential.parse(json);
		assertEquals(cred, cred2);
		assertEquals(cred.toString(), cred2.toString());
		assertTrue(cred2.isGenuine());

		var bytes = cred.toBytes();
		var cred3 = Credential.parse(bytes);
		assertEquals(cred, cred3);
		assertEquals(cred.toString(), cred3.toString());
		assertTrue(cred3.isGenuine());
	}

	@Test
	void complexTest() {
		var issuer = new CryptoIdentity();
		var subject = Id.random();
		var now = System.currentTimeMillis();

		var cred = new CredentialBuilder(issuer)
				.id("profile")
				.type("Profile", "Test")
				.name("John's Profile")
				.description("This is a test profile")
				.validFrom(new Date(now - 15 * DAY))
				.validUntil(new Date(now + 15 * DAY))
				.subject(subject)
				.claim("name", "John Doe")
				.claim("email", "cV9dX@example.com")
				.claim("phone", "+1-123-456-7890")
				.claim("address", "123 Main St, Anytown, USA")
				.claim("city", "Anytown")
				.claim("state", "CA")
				.claim("zip", "12345")
				.claim("country", "USA")
				.build();

		System.out.println(cred);
		System.out.println(cred.toPrettyString());
		System.out.println(Hex.encode(cred.toBytes()));

		assertEquals("profile", cred.getId());
		assertEquals(2, cred.getTypes().size());
		assertEquals("Profile", cred.getTypes().get(0));
		assertEquals("Test", cred.getTypes().get(1));
		assertEquals("John's Profile", cred.getName().orElseThrow());
		assertEquals("This is a test profile", cred.getDescription().orElseThrow());
		assertEquals(issuer.getId(), cred.getIssuer());
		assertEquals(subject, cred.getSubject().getId());
		assertEquals(8, cred.getSubject().getClaims().size());

		assertFalse(cred.selfIssued());
		assertTrue(cred.isValid());
		assertTrue(cred.isGenuine());
		assertDoesNotThrow(cred::validate);

		var json = cred.toString();
		var cred2 = Credential.parse(json);
		assertEquals(cred, cred2);
		assertEquals(cred.toString(), cred2.toString());
		assertTrue(cred2.isGenuine());

		var bytes = cred.toBytes();
		var cred3 = Credential.parse(bytes);
		assertEquals(cred, cred3);
		assertEquals(cred.toString(), cred3.toString());
		assertTrue(cred3.isGenuine());
	}

	@Test
	void beforeValidPeriodTest() {
		var issuer = new CryptoIdentity();
		var subject = Id.random();
		var now = System.currentTimeMillis();

		var cred = new CredentialBuilder(issuer)
				.id("profile")
				.type("Profile")
				.validFrom(new Date(now + 15 * DAY))
				.subject(subject)
				.claim("name", "John Doe")
				.claim("passport", "123456789")
				.claim("credit", 9600)
				.claim("avatar", "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUAAAAFCAYAAACNbyblAAAAHElEQVQI12P4//8/w38GIAXDIBKE0DHxgljNBAAO9TXL0Y4OHwAAAABJRU5ErkJggg==")
				.build();

		System.out.println(cred);
		System.out.println(cred.toPrettyString());
		System.out.println(Hex.encode(cred.toBytes()));

		assertEquals(issuer.getId(), cred.getIssuer());
		assertEquals(subject, cred.getSubject().getId());

		assertFalse(cred.selfIssued());
		assertFalse(cred.isValid());
		assertTrue(cred.isGenuine());
		assertThrows(BeforeValidPeriodException.class, cred::validate);

		var json = cred.toString();
		var cred2 = Credential.parse(json);
		assertEquals(cred, cred2);
		assertEquals(cred.toString(), cred2.toString());
		assertTrue(cred2.isGenuine());

		var bytes = cred.toBytes();
		var cred3 = Credential.parse(bytes);
		assertEquals(cred, cred3);
		assertEquals(cred.toString(), cred3.toString());
		assertTrue(cred3.isGenuine());
	}

	@Test
	void expiredTest() {
		var issuer = new CryptoIdentity();
		var now = System.currentTimeMillis();

		var cred = new CredentialBuilder(issuer)
				.id("emailCredential")
				.type("Email")
				.validFrom(new Date(now - 15 * DAY))
				.validUntil(new Date(now - DAY))
				.claim("name", "John Doe")
				.claim("email", "cV9dX@example.com")
				.build();

		System.out.println(cred);
		System.out.println(cred.toPrettyString());
		System.out.println(Hex.encode(cred.toBytes()));

		assertEquals(issuer.getId(), cred.getIssuer());
		assertEquals(issuer.getId(), cred.getSubject().getId());

		assertTrue(cred.selfIssued());
		assertFalse(cred.isValid());
		assertTrue(cred.isGenuine());
		assertThrows(ExpiredException.class, cred::validate);

		var json = cred.toString();
		var cred2 = Credential.parse(json);
		assertEquals(cred, cred2);
		assertEquals(cred.toString(), cred2.toString());
		assertTrue(cred2.isGenuine());

		var bytes = cred.toBytes();
		var cred3 = Credential.parse(bytes);
		assertEquals(cred, cred3);
		assertEquals(cred.toString(), cred3.toString());
		assertTrue(cred3.isGenuine());
	}

	@Test
	void invalidSignatureTest() {
		var issuer = new CryptoIdentity();

		var cred = new CredentialBuilder(issuer)
				.id("testCredential")
				.type("Profile")
				.claim("name", "John Doe")
				.claim("role", "member")
				.build();

		System.out.println(cred);
		System.out.println(cred.toPrettyString());
		System.out.println(Hex.encode(cred.toBytes()));

		assertEquals(issuer.getId(), cred.getIssuer());
		assertEquals(issuer.getId(), cred.getSubject().getId());

		assertTrue(cred.selfIssued());
		assertTrue(cred.isValid());
		assertTrue(cred.isGenuine());
		assertDoesNotThrow(cred::validate);

		var tampered = Credential.parse(cred.toString().replace("John Doe", "Jane Doe"));
		assertTrue(tampered.selfIssued());
		assertTrue(tampered.isValid());
		assertFalse(tampered.isGenuine());
		assertThrows(InvalidSignatureException.class, tampered::validate);
	}

	@Test
	void builderValidationMessagesArePrecise() {
		var identity = new CryptoIdentity();

		var missingId = assertThrows(IllegalStateException.class,
				() -> new CredentialBuilder(identity).claim("name", "Bob").build());
		assertEquals("Credential builder is invalid: Credential id must be set and non-empty", missingId.getMessage());

		var missingClaim = assertThrows(IllegalStateException.class,
				() -> new CredentialBuilder(identity).id("profile").build());
		assertEquals("Credential builder is invalid: Credential claims must be set and non-empty", missingClaim.getMessage());
	}

	@Test
	void signDataUsesUtf8JsonAndLegacyCborFallbackWorks() {
		var issuer = new CryptoIdentity();
		var cred = new CredentialBuilder(issuer)
				.id("profile")
				.type("BosonProfile")
				.claim("name", "Alice")
				.build();

		byte[] signData = cred.getSignData();
		assertEquals('{', signData[0]);
		assertArrayEquals(new Credential(cred, null).toString().getBytes(StandardCharsets.UTF_8), signData);
		assertTrue(Signature.verify(signData, cred.getSignature(), issuer.getId().toSignatureKey()));
		assertFalse(Signature.verify(new Credential(cred, null).toBytes(), cred.getSignature(), issuer.getId().toSignatureKey()));

		Date signedAt = new Date((System.currentTimeMillis() / 1000) * 1000);
		Credential unsigned = new Credential("profile", List.of("BosonProfile"), null, null,
				issuer.getId(), null, null, null, Map.of("name", "Legacy Alice"), signedAt, null);
		Credential legacy = new Credential(unsigned, issuer.sign(unsigned.toBytes()));

		assertFalse(Signature.verify(legacy.getSignData(), legacy.getSignature(), issuer.getId().toSignatureKey()));
		assertTrue(legacy.isGenuine());
		assertDoesNotThrow(legacy::validate);
		assertTrue(Credential.parse(legacy.toBytes()).isGenuine());
		assertTrue(Credential.parse(legacy.toString()).isGenuine());
	}

	@Test
	void canonicalJsonClaimsRoundTripAndUnsupportedTypesRejected() throws Exception {
		var issuer = new CryptoIdentity();
		Map<String, Object> nested = new LinkedHashMap<>();
		nested.put("city", "Cafe\u0301");
		nested.put("zip", 94107);

		var cred = new CredentialBuilder(issuer)
				.id("profile")
				.type("BosonProfile")
				.claim("cafe\u0301", "Cafe\u0301")
				.claim("verified", true)
				.claim("level", 42L)
				.claim("roles", List.of("admin", "member"))
				.claim("address", nested)
				.build();

		assertEquals("Caf\u00e9", cred.getSubject().getClaim("caf\u00e9"));
		assertEquals(Boolean.TRUE, cred.getSubject().getClaim("verified"));
		assertEquals(42L, ((Number) cred.getSubject().getClaim("level")).longValue());
		assertEquals(List.of("admin", "member"), cred.getSubject().getClaim("roles"));

		var fromCbor = Credential.parse(cred.toBytes());
		assertTrue(fromCbor.isGenuine());
		assertEquals(cred.toString(), fromCbor.toString());

		var fromJson = Credential.parse(cred.toString());
		assertTrue(fromJson.isGenuine());
		assertEquals(cred.toString(), fromJson.toString());

		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("score", 3.14d));
		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("score", 3.14f));
		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("score", new BigDecimal("3.14")));
		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("big", BigInteger.TEN));
		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("raw", new byte[] {1, 2, 3}));
		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("node", Id.random()));
		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("when", new Date()));
		assertThrows(IllegalArgumentException.class, () -> new CredentialBuilder(issuer)
				.id("profile").claim("ip", InetAddress.getByName("198.51.100.7")));
	}
}
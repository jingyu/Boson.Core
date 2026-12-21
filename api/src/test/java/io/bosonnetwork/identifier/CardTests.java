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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import io.bosonnetwork.Id;
import io.bosonnetwork.InvalidSignatureException;
import io.bosonnetwork.crypto.CryptoIdentity;
import io.bosonnetwork.crypto.Signature;
import io.bosonnetwork.utils.Hex;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CardTests {
	@Test
	void simpleCardTest() {
		var identity = new CryptoIdentity();

		var card = new CardBuilder(identity)
				.addCredential("profile", "BosonProfile", "name", "John Doe",
						"avatar", "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUAAAAFCAYAAACNbyblAAAAHElEQVQI12P4//8/w38GIAXDIBKE0DHxgljNBAAO9TXL0Y4OHwAAAABJRU5ErkJggg==")
				.addService("homeNode", "BosonHomeNode", Id.random().toString())
				.build();

		assertEquals(identity.getId(), card.getId());
		assertEquals(1, card.getCredentials().size());
		assertEquals(1, card.getServices().size());

		assertNotNull(card.getCredential("profile"));
		assertNotNull(card.getService("homeNode"));

		assertEquals(1, card.getCredentials("BosonProfile").size());
		assertEquals(1, card.getServices("BosonHomeNode").size());

		Optional<Credential> oc = card.getCredential("profile");
		assertTrue(oc.isPresent());
		Credential cred = oc.get();
		assertTrue(cred.isGenuine());
		assertTrue(cred.isValid());
		assertTrue(cred.selfIssued());

		assertTrue(card.isGenuine());

		System.out.println(card);
		System.out.println(card.toPrettyString());
		System.out.println(Hex.encode(card.toBytes()));

		var json = card.toString();
		var card2 = Card.parse(json);
		assertEquals(card, card2);
		assertEquals(card.toString(), card2.toString());
		assertTrue(card2.isGenuine());

		var bytes = card.toBytes();
		var card3 = Card.parse(bytes);
		assertEquals(card, card3);
		assertEquals(card.toString(), card3.toString());
		assertTrue(card3.isGenuine());
	}

	@Test
	void complexCardTest() {
		var identity = new CryptoIdentity();
		long DAY = 24 * 60 * 60 * 1000;

		var cb = new CardBuilder(identity);
		cb.addCredential().id("profile")
				.type("BosonProfile", "TestProfile")
				.name("John's Profile")
				.description("This is a test profile")
				.validFrom(new Date())
				.validUntil(new Date(System.currentTimeMillis() + DAY * 30))
				.claim("name", "John Doe")
				.claim("avatar", "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUAAAAFCAYAAACNbyblAAAAHElEQVQI12P4//8/w38GIAXDIBKE0DHxgljNBAAO9TXL0Y4OHwAAAABJRU5ErkJggg==")
				.claim("email", "cV9dX@example.com")
				.claim("phone", "+1-123-456-7890")
				.claim("address", "123 Main St, Anytown, USA")
				.claim("city", "Anytown")
				.claim("state", "CA")
				.claim("zip", "12345")
				.claim("country", "USA")
				.build();

		cb.addCredential("passport", "Passport", "name", "John Doe", "number", "123456789");
		cb.addCredential("driverLicense", "DriverLicense", "name", "John Doe", "number", "123456789", "expiration", System.currentTimeMillis() + DAY * 30);

		cb.addService("homeNode", "BosonHomeNode", Id.random().toString(), "sig", "F5r4bSbLamnvpDEiFgfuspszfMMMmQAhBdlhS1ZiliRdc4i-3aXZZ7mzYdkkpffpm3EsfwyDAcV_mwPiKf8cDA");
		cb.addService("messaging", "BMS", Id.random().toString());
		cb.addService("bcr", "CredentialRepo", "https://example.com/bcr", "src", "BosonCards", "token", "123456789");

		var card = cb.build();

		assertEquals(identity.getId(), card.getId());

		assertNotNull(card.getCredential("profile"));
		assertNotNull(card.getCredential("passport"));
		assertNotNull(card.getCredential("driverLicense"));
		assertNotNull(card.getService("homeNode"));
		assertNotNull(card.getService("messaging"));
		assertNotNull(card.getService("bcr"));

		var creds = card.getCredentials();
		assertEquals(3, creds.size());
		assertEquals("profile", creds.get(0).getId());
		assertEquals("passport", creds.get(1).getId());
		assertEquals("driverLicense", creds.get(2).getId());

		var services = card.getServices();
		assertEquals(3, services.size());
		assertEquals("homeNode", services.get(0).getId());
		assertEquals("messaging", services.get(1).getId());
		assertEquals("bcr", services.get(2).getId());

		var oc = card.getCredential("profile", "BosonProfile");
		assertTrue(oc.isPresent());
		Credential cred = oc.get();
		assertTrue(cred.isGenuine());
		assertTrue(cred.isValid());
		assertTrue(cred.selfIssued());

		assertNotNull(card.getService("homeNode", "BosonHomeNode"));

		assertTrue(card.isGenuine());

		System.out.println(card);
		System.out.println(card.toPrettyString());
		System.out.println(Hex.encode(card.toBytes()));

		var json = card.toString();
		var card2 = Card.parse(json);
		assertEquals(card, card2);
		assertEquals(card.toString(), card2.toString());
		assertTrue(card2.isGenuine());

		var bytes = card.toBytes();
		var card3 = Card.parse(bytes);
		assertEquals(card, card3);
		assertEquals(card.toString(), card3.toString());
		assertTrue(card3.isGenuine());
	}

	@Test
	void emptyCardTest() {
		var identity = new CryptoIdentity();
		var card = new CardBuilder(identity).build();

		assertEquals(0, card.getCredentials().size());
		assertEquals(0, card.getServices().size());
		assertTrue(card.isGenuine());

		System.out.println(card);
		System.out.println(card.toPrettyString());
		System.out.println(Hex.encode(card.toBytes()));

		var json = card.toString();
		var card2 = Card.parse(json);
		assertEquals(card, card2);
		assertEquals(card.toString(), card2.toString());

		var bytes = card.toBytes();
		var cards3 = Card.parse(bytes);
		assertEquals(card, cards3);
		assertEquals(card.toString(), cards3.toString());
	}

	@Test
	void modifiedCardTest() {
		var identity = new CryptoIdentity();

		var card = new CardBuilder(identity)
				.addCredential("profile", "BosonProfile", "name", "John Doe", "avatar", "https://example.com/avatar.png")
				.addService("test", "TestService", Id.random().toString())
				.build();

		assertTrue(card.isGenuine());
		assertDoesNotThrow(card::validate);

		System.out.println(card);
		System.out.println(card.toPrettyString());
		System.out.println(Hex.encode(card.toBytes()));

		var tampered = Card.parse(card.toString().replace("John Doe", "Jane Doe"));
		assertFalse(tampered.isGenuine());
		assertThrows(InvalidSignatureException.class, tampered::validate);
	}

	@Test
	void invalidSignatureTest() {
		var identity = new CryptoIdentity();

		var card = new CardBuilder(identity)
				.addCredential("profile", "BosonProfile", "name", "John Doe",
						"avatar", "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUAAAAFCAYAAACNbyblAAAAHElEQVQI12P4//8/w38GIAXDIBKE0DHxgljNBAAO9TXL0Y4OHwAAAABJRU5ErkJggg==")
				.addService("homeNode", "BosonHomeNode", Id.random().toString())
				.build();

		assertEquals(identity.getId(), card.getId());
		assertTrue(card.isGenuine());

		// Corrupt the signature within the serialized form, then re-parse
		// (getSignature() returns a defensive copy, so mutating it does not affect the card).
		byte[] tampered = card.toBytes();
		byte[] sig = card.getSignature();
		int idx = -1;
		for (int i = 0; idx < 0 && i <= tampered.length - sig.length; i++) {
			boolean match = true;
			for (int j = 0; j < sig.length; j++) {
				if (tampered[i + j] != sig[j]) {
					match = false;
					break;
				}
			}
			if (match)
				idx = i;
		}
		assertTrue(idx >= 0);
		tampered[idx] ^= 0x01;
		var tamperedCard = Card.parse(tampered);
		assertFalse(tamperedCard.isGenuine());
		assertThrows(InvalidSignatureException.class, tamperedCard::validate);
	}

	@Test
	void signDataUsesUtf8JsonAndLegacyCborFallbackWorks() {
		var identity = new CryptoIdentity();
		var card = new CardBuilder(identity)
				.addCredential("profile", "BosonProfile", "name", "Alice")
				.addService("homeNode", "BosonHomeNode", Id.random().toString())
				.build();

		byte[] signData = card.getSignData();
		assertEquals('{', signData[0]);
		assertArrayEquals(new Card(card, null).toString().getBytes(StandardCharsets.UTF_8), signData);
		assertTrue(Signature.verify(signData, card.getSignature(), identity.getId().toSignatureKey()));
		assertFalse(Signature.verify(new Card(card, null).toBytes(), card.getSignature(), identity.getId().toSignatureKey()));

		// Legacy CBOR-signed Credential inside a legacy CBOR-signed Card
		Date signedAt = new Date((System.currentTimeMillis() / 1000) * 1000);
		Credential unsignedCred = new Credential("profile", List.of("BosonProfile"), null, null,
				identity.getId(), null, null, null, Map.of("name", "Legacy Alice"), signedAt, null);
		Credential legacyCred = new Credential(unsignedCred, identity.sign(unsignedCred.toBytes()));

		Card unsignedCard = new Card(identity.getId(), List.of(legacyCred),
				List.of(new Card.Service("homeNode", "BosonHomeNode", Id.random().toString(), null)), signedAt);
		Card legacyCard = new Card(unsignedCard, identity.sign(unsignedCard.toBytes()));

		assertFalse(Signature.verify(legacyCard.getSignData(), legacyCard.getSignature(), identity.getId().toSignatureKey()));
		assertTrue(legacyCard.isGenuine());
		assertDoesNotThrow(legacyCard::validate);
		assertTrue(legacyCard.getCredential("profile").orElseThrow().isGenuine());

		var fromCbor = Card.parse(legacyCard.toBytes());
		assertTrue(fromCbor.isGenuine());
		assertTrue(fromCbor.getCredential("profile").orElseThrow().isGenuine());

		var fromJson = Card.parse(legacyCard.toString());
		assertTrue(fromJson.isGenuine());
		assertTrue(fromJson.getCredential("profile").orElseThrow().isGenuine());
	}

	@Test
	void canonicalJsonClaimsAndServicePropertiesRoundTrip() {
		var identity = new CryptoIdentity();
		var nfdKey = "cafe\u0301";
		var nfcKey = "caf\u00e9";
		var nfdVal = "Cafe\u0301";
		var nfcVal = "Caf\u00e9";

		Map<String, Object> nested = new LinkedHashMap<>();
		nested.put("first", nfdVal);
		nested.put("count", 42L);
		nested.put("flags", List.of(true, false));
		nested.put("tags", new Object[] {nfdVal, 7});

		Map<String, Object> claims = new LinkedHashMap<>();
		claims.put(nfdKey, nfdVal);
		claims.put("active", true);
		claims.put("byteVal", (byte) 1);
		claims.put("shortVal", (short) 2);
		claims.put("intVal", 3);
		claims.put("longVal", 1_743_465_600_000L);
		claims.put("nested", nested);

		Map<String, Object> props = new LinkedHashMap<>();
		props.put(nfdKey, nfdVal);
		props.put("enabled", false);
		props.put("priority", 10);
		props.put("ports", List.of(80, 443));
		props.put("meta", nested);

		var card = new CardBuilder(identity)
				.addCredential("profile", "BosonProfile", claims)
				.addService(nfdKey, "TestService", "https://example.com", props)
				.build();

		assertTrue(card.isGenuine());
		var cred = card.getCredential("profile").orElseThrow();
		assertEquals(nfcVal, cred.getSubject().getClaim(nfcKey));
		assertEquals(Boolean.TRUE, cred.getSubject().getClaim("active"));
		assertEquals(1_743_465_600_000L, ((Number) cred.getSubject().getClaim("longVal")).longValue());
		@SuppressWarnings("unchecked")
		Map<String, Object> credNested = cred.getSubject().getClaim("nested");
		assertEquals(List.of("first", "count", "flags", "tags"), List.copyOf(credNested.keySet()));
		assertEquals(nfcVal, credNested.get("first"));
		assertEquals(List.of(nfcVal, 7), credNested.get("tags"));

		var svc = card.getService(nfcKey).orElseThrow();
		assertEquals(nfcVal, svc.getProperty(nfcKey));
		assertEquals(Boolean.FALSE, svc.getProperty("enabled"));
		assertEquals(List.of(80, 443), svc.getProperty("ports"));

		var fromCbor = Card.parse(card.toBytes());
		assertTrue(fromCbor.isGenuine());
		assertTrue(fromCbor.getCredential("profile").orElseThrow().isGenuine());
		assertEquals(card.toString(), fromCbor.toString());

		var fromJson = Card.parse(card.toString());
		assertTrue(fromJson.isGenuine());
		assertTrue(fromJson.getCredential("profile").orElseThrow().isGenuine());
		assertEquals(card.toString(), fromJson.toString());
	}

	@Test
	void unsupportedClaimAndServicePropertyTypesAreRejected() throws Exception {
		var identity = new CryptoIdentity();
		List<Object> rejectedValues = List.of(
				1.5d,
				1.5f,
				new BigDecimal("1.5"),
				BigInteger.valueOf(42),
				new byte[] {1, 2, 3},
				Id.random(),
				new Date(),
				InetAddress.getByName("203.0.113.10"),
				new Object(),
				List.of(1.5d),
				Map.of("nested", new byte[] {1, 2}),
				Map.of(123, "non-string-key"));

		for (Object bad : rejectedValues) {
			assertThrows(IllegalArgumentException.class, () -> new CardBuilder(identity)
					.addCredential("profile", "BosonProfile", "bad", bad),
					"Expected claim rejection for " + bad.getClass().getName());
			assertThrows(IllegalArgumentException.class, () -> new CardBuilder(identity)
					.addService("svc", "TestService", "https://example.com", "bad", bad),
					"Expected service property rejection for " + bad.getClass().getName());
		}

		Map<String, Object> nullValueMap = new LinkedHashMap<>();
		nullValueMap.put("k", null);
		assertThrows(IllegalArgumentException.class, () -> new CardBuilder(identity)
				.addCredential("profile", "BosonProfile", nullValueMap));
		assertThrows(IllegalArgumentException.class, () -> new CardBuilder(identity)
				.addService("svc", "TestService", "https://example.com", nullValueMap));

		Map<String, Object> nullKeyMap = new LinkedHashMap<>();
		nullKeyMap.put(null, "v");
		assertThrows(IllegalArgumentException.class, () -> new CardBuilder(identity)
				.addCredential("profile", "BosonProfile", nullKeyMap));
		assertThrows(IllegalArgumentException.class, () -> new CardBuilder(identity)
				.addService("svc", "TestService", "https://example.com", nullKeyMap));
	}

	@Test
	void signingAndVerificationAreLocaleIndependent() {
		Locale original = Locale.getDefault();
		try {
			var identity = new CryptoIdentity();
			var when = new Date((System.currentTimeMillis() / 1000) * 1000);

			for (Locale nonWestern : List.of(
					Locale.forLanguageTag("ar-EG-u-nu-arab"),
					Locale.forLanguageTag("th-TH-u-ca-buddhist"))) {
				Locale.setDefault(nonWestern);
				var cred = new CredentialBuilder(identity)
						.id("profile")
						.type("BosonProfile")
						.validFrom(when)
						.claim("name", "Alice")
						.build();
				var card = new CardBuilder(identity)
						.addCredential(cred)
						.build();
				assertTrue(card.isGenuine());
				byte[] cbor = card.toBytes();
				String json = card.toString();

				Locale.setDefault(Locale.US);
				assertTrue(Card.parse(cbor).isGenuine());
				assertTrue(Card.parse(json).isGenuine());
				assertTrue(Card.parse(cbor).getCredential("profile").orElseThrow().isGenuine());
				assertTrue(Card.parse(json).getCredential("profile").orElseThrow().isGenuine());

				var usCred = new CredentialBuilder(identity)
						.id("profile")
						.type("BosonProfile")
						.validFrom(when)
						.claim("name", "Bob")
						.build();
				var usCard = new CardBuilder(identity)
						.addCredential(usCred)
						.build();
				byte[] usCbor = usCard.toBytes();
				String usJson = usCard.toString();

				Locale.setDefault(nonWestern);
				assertTrue(Card.parse(usCbor).isGenuine());
				assertTrue(Card.parse(usJson).isGenuine());
			}
		} finally {
			Locale.setDefault(original);
		}
	}
}
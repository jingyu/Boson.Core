package io.bosonnetwork.identifier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.bosonnetwork.InvalidSignatureException;
import io.bosonnetwork.crypto.CryptoIdentity;
import io.bosonnetwork.crypto.Signature;
import io.bosonnetwork.utils.Hex;

public class VouchTests {
	@Test
	void simpleVouchTest() {
		var identity = new CryptoIdentity();

		var vouch = new VouchBuilder(identity)
				.addCredential("profile", "BosonProfile", "name", "John Doe", "email", "cV9dX@example.com")
				.build();

		assertTrue(vouch.getId().isEmpty());
		assertEquals(identity.getId(), vouch.getHolder());
		assertEquals(1, vouch.getCredentials().size());
		assertEquals(1, vouch.getCredentials("BosonProfile").size());
		assertNotNull(vouch.getCredential("profile"));

		for (var cred : vouch.getCredentials()) {
			assertTrue(cred.isGenuine());
			assertTrue(cred.isValid());
			assertTrue(cred.selfIssued());
		}

		assertTrue(vouch.isGenuine());

		System.out.println(vouch);
		System.out.println(vouch.toPrettyString());
		System.out.println(Hex.encode(vouch.toBytes()));

		var json = vouch.toString();
		var vouch2 = Vouch.parse(json);
		assertEquals(vouch, vouch2);
		assertEquals(vouch.toString(), vouch2.toString());
		assertTrue(vouch2.isGenuine());

		var bytes = vouch.toBytes();
		var vouch3 = Vouch.parse(bytes);
		assertEquals(vouch, vouch3);
		assertEquals(vouch.toString(), vouch3.toString());
		assertTrue(vouch3.isGenuine());
	}

	@Test
	void complexVouchTest() {
		var identity = new CryptoIdentity();
		long DAY = 24 * 60 * 60 * 1000;

		var vb = new VouchBuilder(identity)
				.id("testVouch")
				.type("VouchView", "TestVouch");

		vb.addCredential().id("profile")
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

		vb.addCredential("passport", "Passport", "name", "John Doe", "number", "123456789");
		vb.addCredential("driverLicense", "DriverLicense", "name", "John Doe", "number", "123456789", "expiration", System.currentTimeMillis() + DAY * 30);
		var vouch = vb.build();

		assertEquals("testVouch", vouch.getId().orElseThrow());
		assertEquals(2, vouch.getTypes().size());
		assertEquals("VouchView", vouch.getTypes().get(0));
		assertEquals("TestVouch", vouch.getTypes().get(1));
		assertEquals(identity.getId(), vouch.getHolder());

		assertNotNull(vouch.getCredential("profile"));
		assertNotNull(vouch.getCredential("passport"));
		assertNotNull(vouch.getCredential("driverLicense"));

		assertEquals(1, vouch.getCredentials("BosonProfile").size());

		var creds = vouch.getCredentials();
		assertEquals(3, creds.size());
		assertEquals("profile", creds.get(0).getId());
		assertEquals("passport", creds.get(1).getId());
		assertEquals("driverLicense", creds.get(2).getId());

		assertTrue(vouch.isGenuine());

		System.out.println(vouch);
		System.out.println(vouch.toPrettyString());
		System.out.println(Hex.encode(vouch.toBytes()));

		var json = vouch.toString();
		var vouch2 = Vouch.parse(json);
		assertEquals(vouch, vouch2);
		assertEquals(vouch.toString(), vouch2.toString());
		assertTrue(vouch2.isGenuine());

		var bytes = vouch.toBytes();
		var vouch3 = Vouch.parse(bytes);
		assertEquals(vouch, vouch3);
		assertEquals(vouch.toString(), vouch3.toString());
		assertTrue(vouch3.isGenuine());
	}

	@Test
	void emptyVouchTest() {
		var identity = new CryptoIdentity();

		var ex = assertThrows(IllegalStateException.class, () -> new VouchBuilder(identity).build());
		assertEquals("Vouch must include at least one credential", ex.getMessage());
	}

	@Test
	void modifiedVouchTest() {
		var identity = new CryptoIdentity();
		var avatar = new byte[128];
		for (int i = 0; i < avatar.length; i++)
			avatar[i] = (byte) i;

		var vouch = new VouchBuilder(identity)
				.addCredential("profile", "BosonProfile", "name", "John Doe", "avatar", avatar)
				.build();

		assertTrue(vouch.isGenuine());
		assertDoesNotThrow(vouch::validate);

		System.out.println(vouch);
		System.out.println(vouch.toPrettyString());
		System.out.println(Hex.encode(vouch.toBytes()));

		for (int i = 0; i < avatar.length; i++)
			avatar[i] = (byte) (i + 1);

		assertFalse(vouch.isGenuine());
		assertThrows(InvalidSignatureException.class, vouch::validate);
	}

	@Test
	void invalidSignatureTest() {
		var identity = new CryptoIdentity();

		var vouch = new VouchBuilder(identity)
				.addCredential("profile", "BosonProfile", "name", "John Doe",
						"avatar", "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAUAAAAFCAYAAACNbyblAAAAHElEQVQI12P4//8/w38GIAXDIBKE0DHxgljNBAAO9TXL0Y4OHwAAAABJRU5ErkJggg==")
				.build();

		assertEquals(identity.getId(), vouch.getHolder());
		assertTrue(vouch.isGenuine());

		// Corrupt the signature within the serialized form, then re-parse
		// (getSignature() returns a defensive copy, so mutating it does not affect the vouch).
		byte[] tampered = vouch.toBytes();
		byte[] sig = vouch.getSignature();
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
		var tamperedVouch = Vouch.parse(tampered);
		assertFalse(tamperedVouch.isGenuine());
		assertThrows(InvalidSignatureException.class, tamperedVouch::validate);
	}

	@Test
	void signDataUsesUtf8JsonAndLegacyCborFallbackWorks() {
		var holder = new CryptoIdentity();
		var vouch = new VouchBuilder(holder)
				.id("v1")
				.type("TestVouch")
				.addCredential("profile", "BosonProfile", "name", "Alice")
				.build();

		byte[] signData = vouch.getSignData();
		assertEquals('{', signData[0]);
		assertArrayEquals(new Vouch(vouch, null).toString().getBytes(StandardCharsets.UTF_8), signData);
		assertTrue(Signature.verify(signData, vouch.getSignature(), holder.getId().toSignatureKey()));
		assertFalse(Signature.verify(new Vouch(vouch, null).toBytes(), vouch.getSignature(), holder.getId().toSignatureKey()));

		Date signedAt = new Date((System.currentTimeMillis() / 1000) * 1000);
		Credential unsignedCred = new Credential("profile", List.of("BosonProfile"), null, null,
				holder.getId(), null, null, null, Map.of("name", "Legacy Alice"), signedAt, null);
		Credential legacyCred = new Credential(unsignedCred, holder.sign(unsignedCred.toBytes()));

		Vouch unsignedVouch = new Vouch("v1", List.of("TestVouch"), holder.getId(), List.of(legacyCred), signedAt);
		Vouch legacyVouch = new Vouch(unsignedVouch, holder.sign(unsignedVouch.toBytes()));

		assertFalse(Signature.verify(legacyVouch.getSignData(), legacyVouch.getSignature(), holder.getId().toSignatureKey()));
		assertTrue(legacyVouch.isGenuine());
		assertDoesNotThrow(legacyVouch::validate);
		assertTrue(Vouch.parse(legacyVouch.toBytes()).isGenuine());
		assertTrue(Vouch.parse(legacyVouch.toString()).isGenuine());
	}
}
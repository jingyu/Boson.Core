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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import io.bosonnetwork.crypto.CryptoIdentity;
import io.bosonnetwork.crypto.Signature;
import io.bosonnetwork.json.Json;
import io.bosonnetwork.utils.Hex;

/**
 * Cross-language Known-Answer Tests (KAT) verifying JSON and CBOR wire compatibility
 * between Java and Rust for {@link Card}, {@link Credential}, {@link Vouch},
 * {@link DIDDocument}, {@link VerifiableCredential}, and {@link VerifiablePresentation}.
 */
public class IdentifierKatTests {
	private static final String VECTORS_RESOURCE = "/identifier/kat-vectors.json";

	record KatVector(
			String name,
			String kind,
			String signerSeedHex,
			String signerId,
			long signedAtMillis,
			String signDataJson,
			String signatureBase64Url,
			String json,
			String javaCborHex,
			String rustCborHex,
			String compactJson) {
	}

	@SuppressWarnings("unchecked")
	static Stream<Arguments> katVectors() throws IOException {
		try (InputStream in = IdentifierKatTests.class.getResourceAsStream(VECTORS_RESOURCE)) {
			assertNotNull(in, "Missing KAT resource: " + VECTORS_RESOURCE);
			Map<String, Object> root = Json.objectMapper().readValue(in, Map.class);
			assertEquals(1, ((Number) root.get("version")).intValue(), "unexpected KAT version");
			List<Map<String, Object>> list = (List<Map<String, Object>>) root.get("vectors");
			assertNotNull(list);
			assertFalse(list.isEmpty(), "KAT vectors must not be empty");

			return list.stream().map(m -> {
				KatVector vector = new KatVector(
						(String) m.get("name"),
						(String) m.get("kind"),
						(String) m.get("signerSeedHex"),
						(String) m.get("signerId"),
						((Number) m.get("signedAtMillis")).longValue(),
						(String) m.get("signDataJson"),
						(String) m.get("signatureBase64Url"),
						(String) m.get("json"),
						(String) m.get("javaCborHex"),
						(String) m.get("rustCborHex"),
						(String) m.get("compactJson"));
				return Arguments.of(vector.name(), vector);
			});
		}
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("katVectors")
	void katVectorMatchesJsonJavaCborAndRustCbor(String name, KatVector vector) {
		assertFalse(vector.javaCborHex().isEmpty(), name + ": javaCborHex must not be empty");
		assertFalse(vector.rustCborHex().isEmpty(), name + ": rustCborHex must not be empty");

		CryptoIdentity identity = new CryptoIdentity(Signature.KeyPair.fromSeed(Hex.decode(vector.signerSeedHex())));
		assertEquals(vector.signerId(), identity.getId().toBase58String(), name + ": signerId mismatch");

		byte[] signDataBytes = vector.signDataJson().getBytes(StandardCharsets.UTF_8);
		byte[] expectedSig = Json.BASE64_DECODER.decode(vector.signatureBase64Url());
		byte[] computedSig = identity.sign(signDataBytes);
		assertArrayEquals(expectedSig, computedSig, name + ": deterministic Ed25519 signature mismatch");
		assertTrue(Signature.verify(signDataBytes, expectedSig, identity.getId().toSignatureKey()),
				name + ": Ed25519 verification over signDataJson failed");

		switch (vector.kind()) {
			case "card" -> verifyCard(vector, expectedSig);
			case "credential" -> verifyCredential(vector, expectedSig);
			case "vouch" -> verifyVouch(vector, expectedSig);
			case "didDocument" -> verifyDidDocument(vector, expectedSig);
			case "verifiableCredential" -> verifyVerifiableCredential(vector, expectedSig);
			case "verifiablePresentation" -> verifyVerifiablePresentation(vector, expectedSig);
			default -> throw new IllegalArgumentException("Unsupported KAT vector kind: " + vector.kind());
		}
	}

	private static String tamperSignature(KatVector vector) {
		String sig = vector.signatureBase64Url();
		int idx = sig.length() / 2;
		char replacement = sig.charAt(idx) == 'A' ? 'B' : 'A';
		String tamperedSig = sig.substring(0, idx) + replacement + sig.substring(idx + 1);
		assertNotEquals(sig, tamperedSig);
		assertTrue(vector.json().contains(sig));
		return vector.json().replace(sig, tamperedSig);
	}

	private static void verifyCard(KatVector vector, byte[] expectedSig) {
		Card fromJson = Card.parse(vector.json());
		Card fromJavaCbor = Card.parse(Hex.decode(vector.javaCborHex()));
		Card fromRustCbor = Card.parse(Hex.decode(vector.rustCborHex()));

		assertEquals(fromJson, fromJavaCbor);
		assertEquals(fromJson, fromRustCbor);

		for (Card card : List.of(fromJson, fromJavaCbor, fromRustCbor)) {
			assertTrue(card.isGenuine());
			assertEquals(vector.signerId(), card.getId().toBase58String());
			assertEquals(new Date(vector.signedAtMillis()), card.getSignedAt());
			assertArrayEquals(expectedSig, card.getSignature());
			assertEquals(vector.signDataJson(), new String(card.getSignData(), StandardCharsets.UTF_8));
			assertEquals(vector.json(), card.toString());
			assertEquals(vector.javaCborHex(), Hex.encode(card.toBytes()));
			for (Credential cred : card.getCredentials()) {
				assertTrue(cred.isGenuine());
			}
		}

		assertFalse(Card.parse(tamperSignature(vector)).isGenuine());
	}

	private static void verifyCredential(KatVector vector, byte[] expectedSig) {
		Credential fromJson = Credential.parse(vector.json());
		Credential fromJavaCbor = Credential.parse(Hex.decode(vector.javaCborHex()));
		Credential fromRustCbor = Credential.parse(Hex.decode(vector.rustCborHex()));

		assertEquals(fromJson, fromJavaCbor);
		assertEquals(fromJson, fromRustCbor);

		for (Credential cred : List.of(fromJson, fromJavaCbor, fromRustCbor)) {
			assertTrue(cred.isGenuine());
			assertEquals(vector.signerId(), cred.getIssuer().toBase58String());
			assertEquals(new Date(vector.signedAtMillis()), cred.getSignedAt());
			assertArrayEquals(expectedSig, cred.getSignature());
			assertEquals(vector.signDataJson(), new String(cred.getSignData(), StandardCharsets.UTF_8));
			assertEquals(vector.json(), cred.toString());
			assertEquals(vector.javaCborHex(), Hex.encode(cred.toBytes()));
		}

		assertFalse(Credential.parse(tamperSignature(vector)).isGenuine());
	}

	private static void verifyVouch(KatVector vector, byte[] expectedSig) {
		Vouch fromJson = Vouch.parse(vector.json());
		Vouch fromJavaCbor = Vouch.parse(Hex.decode(vector.javaCborHex()));
		Vouch fromRustCbor = Vouch.parse(Hex.decode(vector.rustCborHex()));

		assertEquals(fromJson, fromJavaCbor);
		assertEquals(fromJson, fromRustCbor);

		for (Vouch vouch : List.of(fromJson, fromJavaCbor, fromRustCbor)) {
			assertTrue(vouch.isGenuine());
			assertEquals(vector.signerId(), vouch.getHolder().toBase58String());
			assertEquals(new Date(vector.signedAtMillis()), vouch.getSignedAt());
			assertArrayEquals(expectedSig, vouch.getSignature());
			assertEquals(vector.signDataJson(), new String(vouch.getSignData(), StandardCharsets.UTF_8));
			assertEquals(vector.json(), vouch.toString());
			assertEquals(vector.javaCborHex(), Hex.encode(vouch.toBytes()));
		}

		assertFalse(Vouch.parse(tamperSignature(vector)).isGenuine());
	}

	private static void verifyDidDocument(KatVector vector, byte[] expectedSig) {
		DIDDocument fromJson = DIDDocument.parse(vector.json());
		DIDDocument fromJavaCbor = DIDDocument.parse(Hex.decode(vector.javaCborHex()));
		DIDDocument fromRustCbor = DIDDocument.parse(Hex.decode(vector.rustCborHex()));

		assertEquals(fromJson, fromJavaCbor);
		assertEquals(fromJson, fromRustCbor);

		for (DIDDocument doc : List.of(fromJson, fromJavaCbor, fromRustCbor)) {
			assertTrue(doc.isGenuine());
			assertEquals(vector.signerId(), doc.getId().toBase58String());
			assertEquals(new Date(vector.signedAtMillis()), doc.getProof().getCreated());
			assertArrayEquals(expectedSig, doc.getProof().getProofValue());
			assertEquals(vector.signDataJson(), new String(doc.getSignData(), StandardCharsets.UTF_8));
			assertEquals(vector.json(), doc.toString());
			assertEquals(vector.javaCborHex(), Hex.encode(doc.toBytes()));

			Card card = doc.toCard();
			assertTrue(card.isGenuine());
			assertEquals(vector.compactJson(), card.toString());
		}

		assertFalse(DIDDocument.parse(tamperSignature(vector)).isGenuine());
	}

	private static void verifyVerifiableCredential(KatVector vector, byte[] expectedSig) {
		VerifiableCredential fromJson = VerifiableCredential.parse(vector.json());
		VerifiableCredential fromJavaCbor = VerifiableCredential.parse(Hex.decode(vector.javaCborHex()));
		VerifiableCredential fromRustCbor = VerifiableCredential.parse(Hex.decode(vector.rustCborHex()));

		assertEquals(fromJson, fromJavaCbor);
		assertEquals(fromJson, fromRustCbor);

		for (VerifiableCredential vc : List.of(fromJson, fromJavaCbor, fromRustCbor)) {
			assertTrue(vc.isGenuine());
			assertEquals(vector.signerId(), vc.getIssuer().toBase58String());
			assertEquals(new Date(vector.signedAtMillis()), vc.getProof().getCreated());
			assertArrayEquals(expectedSig, vc.getProof().getProofValue());
			assertEquals(vector.signDataJson(), new String(vc.getSignData(), StandardCharsets.UTF_8));
			assertEquals(vector.json(), vc.toString());
			assertEquals(vector.javaCborHex(), Hex.encode(vc.toBytes()));

			Credential cred = vc.toCredential();
			assertTrue(cred.isGenuine());
			assertEquals(vector.compactJson(), cred.toString());
		}

		assertFalse(VerifiableCredential.parse(tamperSignature(vector)).isGenuine());
	}

	private static void verifyVerifiablePresentation(KatVector vector, byte[] expectedSig) {
		VerifiablePresentation fromJson = VerifiablePresentation.parse(vector.json());
		VerifiablePresentation fromJavaCbor = VerifiablePresentation.parse(Hex.decode(vector.javaCborHex()));
		VerifiablePresentation fromRustCbor = VerifiablePresentation.parse(Hex.decode(vector.rustCborHex()));

		assertEquals(fromJson, fromJavaCbor);
		assertEquals(fromJson, fromRustCbor);

		for (VerifiablePresentation vp : List.of(fromJson, fromJavaCbor, fromRustCbor)) {
			assertTrue(vp.isGenuine());
			assertEquals(vector.signerId(), vp.getHolder().toBase58String());
			assertEquals(new Date(vector.signedAtMillis()), vp.getProof().getCreated());
			assertArrayEquals(expectedSig, vp.getProof().getProofValue());
			assertEquals(vector.signDataJson(), new String(vp.getSignData(), StandardCharsets.UTF_8));
			assertEquals(vector.json(), vp.toString());
			assertEquals(vector.javaCborHex(), Hex.encode(vp.toBytes()));

			Vouch vouch = vp.toVouch();
			assertTrue(vouch.isGenuine());
			assertEquals(vector.compactJson(), vouch.toString());
		}

		assertFalse(VerifiablePresentation.parse(tamperSignature(vector)).isGenuine());
	}
}

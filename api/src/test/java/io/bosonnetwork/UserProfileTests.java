package io.bosonnetwork;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.bosonnetwork.crypto.CryptoIdentity;
import io.bosonnetwork.identifier.Card;
import io.bosonnetwork.identifier.DIDDocument;
import io.bosonnetwork.json.Json;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UserProfileTests {
	@Test
	void testBuilderAndFromCard() {
		Identity identity = new CryptoIdentity();
		Id homeNode = Id.random();
		Id messagingPeer = Id.random();

		UserProfile profile = UserProfile.builder(identity)
				.name("John Doe")
				.avatar("https://example.com/avatar.png")
				.bio("A boson user")
				.homeNode(homeNode)
				.messagingHomePeer(messagingPeer)
				.build();

		assertNotNull(profile);
		assertEquals(identity.getId(), profile.getId());
		assertEquals("John Doe", profile.getName().orElseThrow());
		assertEquals("https://example.com/avatar.png", profile.getAvatar().orElseThrow());
		assertEquals("A boson user", profile.getBio().orElseThrow());
		assertEquals(homeNode, profile.getHomeNode().orElseThrow());
		assertEquals(messagingPeer, profile.getMessagingHomePeer().orElseThrow());

		Card card = profile.getCard();
		assertNotNull(card);
		assertTrue(card.isGenuine());
		System.out.println(Json.toPrettyString(card));
		System.out.println("\n================\n");
		System.out.println(Json.toPrettyString(DIDDocument.fromCard(card)));

		// Test fromCard directly and after CBOR / JSON round-trips
		for (Card candidate : new Card[] {card, Card.parse(card.toBytes()), Card.parse(card.toString())}) {
			assertTrue(candidate.isGenuine());
			UserProfile parsed = UserProfile.fromCard(candidate);
			assertNotNull(parsed);
			assertEquals(profile.getId(), parsed.getId());
			assertEquals(profile.getName(), parsed.getName());
			assertEquals(profile.getAvatar(), parsed.getAvatar());
			assertEquals(profile.getBio(), parsed.getBio());
			assertEquals(profile.getHomeNode(), parsed.getHomeNode());
			assertEquals(profile.getMessagingHomePeer(), parsed.getMessagingHomePeer());
		}
	}

	@Test
	void aChannelsProfileSaysItIsAChannel() {
		Identity channel = new CryptoIdentity();
		UserProfile profile = UserProfile.builder(channel).name("Channel").messagingHomePeer(Id.random()).channel().build();
		assertTrue(profile.isChannel());
		assertTrue(UserProfile.fromCard(profile.getCard()).isChannel());

		UserProfile user = UserProfile.builder(new CryptoIdentity()).name("User").build();
		assertFalse(user.isChannel());
		assertFalse(UserProfile.fromCard(user.getCard()).isChannel());
	}

	private static Card parseLegacyCborProfileCard(Identity identity, Map<String, Object> rawClaims) throws Exception {
		Date signedAt = new Date((System.currentTimeMillis() / 1000) * 1000);
		Map<String, Object> subject = new LinkedHashMap<>(rawClaims);

		Map<String, Object> credMap = new LinkedHashMap<>();
		credMap.put("id", "profile");
		credMap.put("t", List.of("BosonProfile"));
		credMap.put("i", identity.getId());
		credMap.put("s", subject);
		credMap.put("sat", signedAt);
		byte[] credSig = identity.sign(Json.objectMapper().writeValueAsBytes(credMap));
		credMap.put("sig", credSig);

		Map<String, Object> cardMap = new LinkedHashMap<>();
		cardMap.put("id", identity.getId());
		cardMap.put("c", List.of(credMap));
		cardMap.put("sat", signedAt);
		byte[] cardSig = identity.sign(Json.objectMapper().writeValueAsBytes(cardMap));
		cardMap.put("sig", cardSig);

		return Card.parse(Json.cborMapper().writeValueAsBytes(cardMap));
	}

	@Test
	void fromCardAcceptsCanonicalIdAndLegacyBinaryClaims() throws Exception {
		Identity identity = new CryptoIdentity();
		Id homeNode = Id.random();
		Id messagingPeer = Id.random();

		// Canonical Base58 string claims built via CardBuilder
		Card cardWithBase58 = Card.builder(identity)
				.addCredential("profile", "BosonProfile", Map.of(
						"name", "Alice",
						"homeNode", homeNode.toBase58String(),
						"messagingHomePeer", messagingPeer.toBase58String()))
				.build();

		for (Card candidate : new Card[] {cardWithBase58, Card.parse(cardWithBase58.toBytes()), Card.parse(cardWithBase58.toString())}) {
			assertTrue(candidate.isGenuine());
			UserProfile parsed = UserProfile.fromCard(candidate);
			assertEquals(homeNode, parsed.getHomeNode().orElseThrow());
			assertEquals(messagingPeer, parsed.getMessagingHomePeer().orElseThrow());
		}

		// Legacy CBOR cards carrying 32-byte binary ID claims still parse and verify
		Map<String, Object> binaryClaims = new LinkedHashMap<>();
		binaryClaims.put("name", "Bob");
		binaryClaims.put("homeNode", homeNode.getBytes());
		binaryClaims.put("messagingHomePeer", messagingPeer.getBytes());
		Card parsedCbor = parseLegacyCborProfileCard(identity, binaryClaims);
		assertTrue(parsedCbor.isGenuine());
		UserProfile parsedBinary = UserProfile.fromCard(parsedCbor);
		assertEquals(homeNode, parsedBinary.getHomeNode().orElseThrow());
		assertEquals(messagingPeer, parsedBinary.getMessagingHomePeer().orElseThrow());

		// W3C DID string form is also accepted by Id.of(String)
		Card cardWithDidStrings = Card.builder(identity)
				.addCredential("profile", "BosonProfile", Map.of(
						"name", "Carol",
						"homeNode", homeNode.toDIDString(),
						"messagingHomePeer", messagingPeer.toDIDString()))
				.build();
		UserProfile parsedDid = UserProfile.fromCard(Card.parse(cardWithDidStrings.toBytes()));
		assertEquals(homeNode, parsedDid.getHomeNode().orElseThrow());
		assertEquals(messagingPeer, parsedDid.getMessagingHomePeer().orElseThrow());
	}

	@Test
	void fromCardRejectsInvalidProfileClaimsWithCause() throws Exception {
		Identity identity = new CryptoIdentity();

		Card badHomeNodeString = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "homeNode", "not-a-valid-id")
				.build();
		IllegalArgumentException ex1 = assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(badHomeNodeString));
		assertNotNull(ex1.getCause());

		Card badHomeNodeBytes = parseLegacyCborProfileCard(identity, Map.of("homeNode", new byte[16]));
		IllegalArgumentException ex2 = assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(badHomeNodeBytes));
		assertNotNull(ex2.getCause());

		Card badHomeNodeType = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "homeNode", 12345)
				.build();
		assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(badHomeNodeType));

		Card badPeerString = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "messagingHomePeer", "not-a-valid-id")
				.build();
		IllegalArgumentException ex3 = assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(badPeerString));
		assertNotNull(ex3.getCause());

		Card badPeerBytes = parseLegacyCborProfileCard(identity, Map.of("messagingHomePeer", new byte[8]));
		IllegalArgumentException ex4 = assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(badPeerBytes));
		assertNotNull(ex4.getCause());

		Card badPeerType = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "messagingHomePeer", Boolean.TRUE)
				.build();
		assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(badPeerType));

		Card nonStringName = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "name", 42)
				.build();
		assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(nonStringName));
	}
}

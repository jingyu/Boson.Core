package io.bosonnetwork;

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

	@Test
	void fromCardAcceptsCanonicalIdAndLegacyBinaryClaims() {
		Identity identity = new CryptoIdentity();
		Id homeNode = Id.random();
		Id messagingPeer = Id.random();

		// Passing Id objects through CardBuilder normalizes them to canonical Base58 strings
		Card cardWithIds = Card.builder(identity)
				.addCredential("profile", "BosonProfile", Map.of(
						"name", "Alice",
						"homeNode", homeNode,
						"messagingHomePeer", messagingPeer))
				.build();

		for (Card candidate : new Card[] {cardWithIds, Card.parse(cardWithIds.toBytes()), Card.parse(cardWithIds.toString())}) {
			assertTrue(candidate.isGenuine());
			UserProfile parsed = UserProfile.fromCard(candidate);
			assertEquals(homeNode, parsed.getHomeNode().orElseThrow());
			assertEquals(messagingPeer, parsed.getMessagingHomePeer().orElseThrow());
		}

		// Legacy CBOR cards with 32-byte binary ID claims
		Card cardWithBytes = Card.builder(identity)
				.addCredential("profile", "BosonProfile", Map.of(
						"name", "Bob",
						"homeNode", homeNode.getBytes(),
						"messagingHomePeer", messagingPeer.getBytes()))
				.build();

		Card parsedCbor = Card.parse(cardWithBytes.toBytes());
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
	void fromCardRejectsInvalidProfileClaimsWithCause() {
		Identity identity = new CryptoIdentity();

		Card badHomeNodeString = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "homeNode", "not-a-valid-id")
				.build();
		IllegalArgumentException ex1 = assertThrows(IllegalArgumentException.class, () -> UserProfile.fromCard(badHomeNodeString));
		assertNotNull(ex1.getCause());

		Card badHomeNodeBytes = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "homeNode", new byte[16])
				.build();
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

		Card badPeerBytes = Card.builder(identity)
				.addCredential("profile", "BosonProfile", "messagingHomePeer", new byte[8])
				.build();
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

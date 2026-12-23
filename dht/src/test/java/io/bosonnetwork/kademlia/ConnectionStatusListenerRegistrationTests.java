/*
 * Copyright (c) 2026 -      bosonnetwork.io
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

package io.bosonnetwork.kademlia;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import io.vertx.core.Context;
import io.vertx.core.Vertx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.bosonnetwork.ConnectionStatusListener;
import io.bosonnetwork.ListenerRegistration;
import io.bosonnetwork.NodeConfiguration;
import io.bosonnetwork.kademlia.impl.Network;

class ConnectionStatusListenerRegistrationTests {
	private Vertx vertx;
	private Context context;
	private KadNode.ListenerProxy proxy;

	@BeforeEach
	void setUp() {
		vertx = Vertx.vertx();
		context = vertx.getOrCreateContext();
		proxy = new KadNode.ListenerProxy();
		proxy.setContext(context);
	}

	@AfterEach
	void tearDown() throws Exception {
		vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
	}

	private void drainContext() throws Exception {
		var drained = new CompletableFuture<Void>();
		context.runOnContext(v -> drained.complete(null));
		drained.get(5, TimeUnit.SECONDS);
	}

	private static ConnectionStatusListener recordingListener(List<String> events) {
		return new ConnectionStatusListener() {
			@Override
			public void connecting() {
				events.add("connecting");
			}

			@Override
			public void connected() {
				events.add("connected");
			}

			@Override
			public void disconnected() {
				events.add("disconnected");
			}
		};
	}

	@Test
	void kadNodeRejectsNullAndReturnsCloseableRegistration(@TempDir Path tempDir) {
		var config = NodeConfiguration.builder()
				.vertx(vertx)
				.host4("192.0.2.1")
				.port(39001)
				.generateKeyPair()
				.dataDir(tempDir)
				.developerMode(true)
				.build();
		var node = new KadNode(config);

		assertThrows(NullPointerException.class, () -> node.addConnectionStatusListener(null));

		var registration = node.addConnectionStatusListener(new ConnectionStatusListener() {});
		assertNotNull(registration);
		assertDoesNotThrow(() -> {
			registration.close();
			registration.close();
		});
	}

	@Test
	void closeStopsFutureNotificationsAndIsIdempotent() throws Exception {
		var firstEvents = Collections.synchronizedList(new ArrayList<String>());
		var secondEvents = Collections.synchronizedList(new ArrayList<String>());

		var first = proxy.add(recordingListener(firstEvents));
		var second = proxy.add(recordingListener(secondEvents));

		proxy.connecting(Network.IPv4);
		proxy.connected(Network.IPv4);
		drainContext();

		assertEquals(List.of("connecting", "connected"), firstEvents);
		assertEquals(List.of("connecting", "connected"), secondEvents);

		first.close();
		first.close();

		proxy.disconnected(Network.IPv4);
		drainContext();

		assertEquals(List.of("connecting", "connected"), firstEvents);
		assertEquals(List.of("connecting", "connected", "disconnected"), secondEvents);

		second.close();
	}

	@Test
	void duplicateRegistrationsOfSameListenerAreIndependent() throws Exception {
		var events = Collections.synchronizedList(new ArrayList<String>());
		var shared = recordingListener(events);

		var first = proxy.add(shared);
		var second = proxy.add(shared);

		proxy.connecting(Network.IPv4);
		drainContext();
		assertEquals(List.of("connecting", "connecting"), events);

		first.close();
		first.close();

		proxy.connected(Network.IPv4);
		drainContext();
		assertEquals(List.of("connecting", "connecting", "connected"), events);

		second.close();

		proxy.disconnected(Network.IPv4);
		drainContext();
		assertEquals(List.of("connecting", "connecting", "connected"), events);
	}

	@Test
	void closeInsideCallbackRemovesOnlyThatRegistration() throws Exception {
		var selfEvents = Collections.synchronizedList(new ArrayList<String>());
		var siblingEvents = Collections.synchronizedList(new ArrayList<String>());
		var selfRegistration = new AtomicReference<ListenerRegistration>();

		selfRegistration.set(proxy.add(new ConnectionStatusListener() {
			@Override
			public void connected() {
				selfEvents.add("connected");
				selfRegistration.get().close();
			}

			@Override
			public void disconnected() {
				selfEvents.add("disconnected");
			}
		}));
		var sibling = proxy.add(recordingListener(siblingEvents));

		proxy.connected(Network.IPv4);
		drainContext();
		proxy.disconnected(Network.IPv4);
		drainContext();

		assertEquals(List.of("connected"), selfEvents);
		assertEquals(List.of("connected", "disconnected"), siblingEvents);

		sibling.close();
	}

	@Test
	void closeSuppressesQueuedCallbackBeforeExecution() throws Exception {
		var closedEvents = Collections.synchronizedList(new ArrayList<String>());
		var activeEvents = Collections.synchronizedList(new ArrayList<String>());

		var closedReg = proxy.add(recordingListener(closedEvents));
		var activeReg = proxy.add(recordingListener(activeEvents));

		var scheduled = new CompletableFuture<Void>();
		context.runOnContext(v -> {
			proxy.connected(Network.IPv4);
			closedReg.close();
			scheduled.complete(null);
		});
		scheduled.get(5, TimeUnit.SECONDS);
		drainContext();

		assertEquals(List.of(), closedEvents);
		assertEquals(List.of("connected"), activeEvents);

		activeReg.close();
	}

	@Test
	void tryWithResourcesDetachesListenerOnExit() throws Exception {
		var events = Collections.synchronizedList(new ArrayList<String>());
		try (ListenerRegistration ignored = proxy.add(recordingListener(events))) {
			proxy.connecting(Network.IPv4);
			drainContext();
		}

		proxy.connected(Network.IPv4);
		drainContext();

		assertEquals(List.of("connecting"), events);
	}

	@Test
	void throwingListenerDoesNotBlockOtherListeners() throws Exception {
		var events = Collections.synchronizedList(new ArrayList<String>());
		var failing = proxy.add(new ConnectionStatusListener() {
			@Override
			public void connected() {
				throw new RuntimeException("boom");
			}
		});
		var healthy = proxy.add(recordingListener(events));

		proxy.connected(Network.IPv4);
		drainContext();

		assertEquals(List.of("connected"), events);

		failing.close();
		healthy.close();
	}
}

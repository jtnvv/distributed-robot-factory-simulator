package fr.tp.inf112.projects.robotsim.app;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.databind.jsontype.PolymorphicTypeValidator;

import fr.tp.inf112.projects.canvas.controller.Observer;
import fr.tp.inf112.projects.canvas.model.Canvas;
import fr.tp.inf112.projects.canvas.model.CanvasPersistenceManager;
import fr.tp.inf112.projects.canvas.model.impl.BasicPoint;
import fr.tp.inf112.projects.graph.impl.BasicVertex;
import fr.tp.inf112.projects.robotsim.model.Component;
import fr.tp.inf112.projects.robotsim.model.Factory;
import fr.tp.inf112.projects.robotsim.model.LocalFactoryModelChangedNotifier;
import fr.tp.inf112.projects.robotsim.model.shapes.PositionedShape;

public class RemoteSimulatorController extends SimulatorController {

	private static final Logger LOGGER = Logger.getLogger(RemoteSimulatorController.class.getName());

	public static final String SERVER_HOST = "localhost";

	public static final int SERVER_PORT = 8080;

	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

	private final HttpClient httpClient;

	private final ObjectMapper objectMapper;

	private final LocalFactoryModelChangedNotifier notifier;

	private volatile boolean animationRunning;

	private volatile String runningFactoryId;

	private Thread viewerUpdater;

	public RemoteSimulatorController(final CanvasPersistenceManager persistenceManager) {
		this(null, persistenceManager);
	}

	public RemoteSimulatorController(final Factory factoryModel,
									 final CanvasPersistenceManager persistenceManager) {
		super(factoryModel, persistenceManager);

		notifier = new LocalFactoryModelChangedNotifier();
		animationRunning = false;

		if (factoryModel != null) {
			factoryModel.setNotifier(notifier);
		}

		httpClient = HttpClient.newHttpClient();

		objectMapper = new ObjectMapper();
		final PolymorphicTypeValidator typeValidator = BasicPolymorphicTypeValidator.builder()
				.allowIfSubType(PositionedShape.class.getPackageName())
				.allowIfSubType(Component.class.getPackageName())
				.allowIfSubType(BasicVertex.class.getPackageName())
				.allowIfSubType(BasicPoint.class.getPackageName())
				.allowIfSubType(ArrayList.class.getName())
				.allowIfSubType(LinkedHashSet.class.getName())
				.build();
		objectMapper.activateDefaultTyping(typeValidator, ObjectMapper.DefaultTyping.NON_FINAL);
	}

	@Override
	public boolean addObserver(final Observer observer) {
		return notifier.addObserver(observer);
	}

	@Override
	public boolean removeObserver(final Observer observer) {
		return notifier.removeObserver(observer);
	}

	@Override
	public void setCanvas(final Canvas canvasModel) {
		final String previousFactoryId = runningFactoryId;

		if (animationRunning && canvasModel != null && Thread.currentThread() != viewerUpdater
				&& !Objects.equals(canvasModel.getId(), previousFactoryId)) {
			LOGGER.info("Stopping the simulation of '" + previousFactoryId + "' before opening '" + canvasModel.getId() + "'");
			stopAnimation();
		}

		super.setCanvas(canvasModel);

		final Factory factory = (Factory) getCanvas();

		if (factory != null) {
			factory.setNotifier(notifier);
		}

		notifier.notifyObservers();
	}

	public void setCanvas(final String canvasAsJson) {
		try {
			final Factory factory = objectMapper.readValue(canvasAsJson, Factory.class);
			final String expectedFactoryId = runningFactoryId;

			if (expectedFactoryId == null || !expectedFactoryId.equals(factory.getId())) {
				LOGGER.fine("Ignoring a snapshot of factory model '" + factory.getId()
						+ "' because the running simulation is '" + expectedFactoryId + "'.");

				return;
			}

			setCanvas(factory);
		}
		catch (final IOException ex) {
			LOGGER.log(Level.SEVERE, "Cannot parse the received factory model.", ex);
		}
	}

	@Override
	public boolean isAnimationRunning() {
		return animationRunning;
	}

	@Override
	public void startAnimation() {
		final Canvas canvas = getCanvas();

		if (canvas == null || canvas.getId() == null) {
			showError("The factory model has no identifier yet. Save it or open a saved model before starting the simulation.", null);

			return;
		}

		final String factoryId = canvas.getId();

		try {
			if (!callService("start", factoryId)) {
				showError("The simulation of factory model '" + factoryId + "' could not be started. "
						+ "Check that the persistence server and the simulation service are running "
						+ "and that the model has been saved on the persistence server.", null);

				return;
			}

			setCanvas(getFactory());
			runningFactoryId = factoryId;
			animationRunning = true;

			viewerUpdater = new Thread(new Runnable() {

				@Override
				public void run() {
					try {
						final FactorySimulationEventConsumer consumer = new FactorySimulationEventConsumer(RemoteSimulatorController.this);
						consumer.consumeMessages();
					}
					catch (final RuntimeException ex) {
						LOGGER.log(Level.SEVERE, "The simulation event consumer of factory model '" + factoryId + "' failed.", ex);
					}
				}
			});
			viewerUpdater.start();
		}
		catch (final InterruptedException | URISyntaxException | IOException ex) {
			showError("Cannot start the simulation of factory model '" + factoryId + "': " + ex
					+ ". Check that the persistence server and the simulation service are running.", ex);
		}
	}

	@Override
	public void stopAnimation() {
		final String factoryId = runningFactoryId != null ? runningFactoryId : getCanvas().getId();

		try {
			if (!callService("stop", factoryId)) {
				showError("The simulation of factory model '" + factoryId + "' could not be stopped. "
						+ "Check that the simulation service is running and that the model is being simulated.", null);
			}
		}
		catch (final URISyntaxException | IOException ex) {
			showError("Cannot stop the simulation of factory model '" + factoryId + "': " + ex
					+ ". Check that the simulation service is running.", ex);
		}
		catch (final InterruptedException ex) {
			Thread.currentThread().interrupt();
			showError("Interrupted while stopping the simulation of factory model '" + factoryId + "'.", ex);
		}
		finally {
			animationRunning = false;
			runningFactoryId = null;

			final Thread updater = viewerUpdater;

			if (updater != null && Thread.currentThread() != updater) {
				try {
					updater.join(2000);
				}
				catch (final InterruptedException ex) {
					Thread.currentThread().interrupt();
				}

				viewerUpdater = null;
			}
		}

		final Factory factory = (Factory) getCanvas();

		if (factory != null) {
			factory.stopSimulation();
		}
	}

	private void showError(final String message, final Throwable cause) {
		LOGGER.log(Level.SEVERE, message, cause);
		SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null, message, "Simulation", JOptionPane.ERROR_MESSAGE));
	}

	private boolean callService(final String operation, final String factoryId)
	throws URISyntaxException, IOException, InterruptedException {
		final URI uri = new URI("http", null, SERVER_HOST, SERVER_PORT, "/simulation/" + operation + "/" + factoryId, null, null);
		final HttpRequest request = HttpRequest.newBuilder().uri(uri).timeout(REQUEST_TIMEOUT).GET().build();
		final HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

		return response.statusCode() == 200 && Boolean.parseBoolean(response.body());
	}

	private Factory getFactory()
	throws URISyntaxException, IOException, InterruptedException {
		final String factoryId = getCanvas().getId();
		final URI uri = new URI("http", null, SERVER_HOST, SERVER_PORT, "/simulation/" + factoryId, null, null);
		final HttpRequest request = HttpRequest.newBuilder().uri(uri).timeout(REQUEST_TIMEOUT).GET().build();
		final HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

		if (response.statusCode() != 200) {
			throw new IOException("The simulation service answered with status " + response.statusCode() + ".");
		}

		return objectMapper.readValue(response.body(), Factory.class);
	}
}

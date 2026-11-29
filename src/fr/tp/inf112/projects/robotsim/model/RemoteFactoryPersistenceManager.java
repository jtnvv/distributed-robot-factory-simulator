package fr.tp.inf112.projects.robotsim.model;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;

import fr.tp.inf112.projects.canvas.model.Canvas;
import fr.tp.inf112.projects.canvas.model.CanvasChooser;
import fr.tp.inf112.projects.canvas.model.impl.AbstractCanvasPersistenceManager;
import fr.tp.inf112.projects.robotsim.app.FactoryPersistenceServer;
import fr.tp.inf112.projects.robotsim.app.SimulatorApplication;

public class RemoteFactoryPersistenceManager extends AbstractCanvasPersistenceManager {

	public static final String SERVER_HOST = "localhost";

	public RemoteFactoryPersistenceManager(final CanvasChooser canvasChooser) {
		super(canvasChooser);
	}

	static Object sendRequest(final Object request)
	throws IOException {
		try (final Socket socket = new Socket(SERVER_HOST, FactoryPersistenceServer.PORT)) {
			final ObjectOutputStream objOutputStream = new ObjectOutputStream(socket.getOutputStream());
			objOutputStream.writeObject(request);
			objOutputStream.flush();

			final ObjectInputStream objInputStream = new ObjectInputStream(socket.getInputStream());
			final Object response = objInputStream.readObject();

			if (response instanceof IOException) {
				throw new IOException((IOException) response);
			}

			return response;
		}
		catch (final ClassNotFoundException ex) {
			throw new IOException(ex);
		}
	}

	@Override
	public Canvas read(final String canvasId)
	throws IOException {
		return (Canvas) sendRequest(canvasId);
	}

	@Override
	public void persist(final Canvas canvasModel)
	throws IOException {
		final CanvasChooser canvasChooser = getCanvasChooser();
		final String originalId = canvasModel.getId();

		if (canvasChooser == null || !SimulatorApplication.DEFAULT_FACTORY_ID.equals(originalId)) {
			sendRequest(canvasModel);

			return;
		}

		final String newId = canvasChooser.newCanvasId();

		if (newId == null) {
			return;
		}

		if (SimulatorApplication.DEFAULT_FACTORY_ID.equals(newId)) {
			sendRequest(canvasModel);

			return;
		}

		canvasModel.setId(newId);

		try {
			sendRequest(canvasModel);
		}
		finally {
			canvasModel.setId(originalId);
		}
	}

	@Override
	public boolean delete(final Canvas canvasModel)
	throws IOException {
		throw new UnsupportedOperationException("The delete operation is never called by the simulator.");
	}
}

Students:
- Jonathan David VELOSA LOZANO
- Daniel Felipe PEREZ CHAPARRO

# Robotic Factory Simulator

Four components, all on `localhost`:

| Component | Port |
|---|---|
| Kafka broker | 9092 |
| Persistence server (`FactoryPersistenceServer`) | 8888 |
| Simulation service (Spring Boot) | 8080 |
| GUI (`SimulatorApplication`) | – |

These ports must be free.

## Project structure

```
.
├── src/fr/tp/inf112/projects/robotsim/
│   ├── app/          # GUI and persistence server
│   └── model/        # Factory model (motion, path, shapes)
├── fr.tp.slr201.projects.robotsim.service.simulation/   # Spring Boot simulation service (Maven)
├── libs/             # Jars: canvas viewer, JGraphT, Jackson, Kafka client
├── config/           # Logging config and Eclipse launch file
├── doc/              # Javadoc
├── data/             # Saved factory models
├── Dockerfile
└── docker-compose.yml
```

## Option 1: Docker Compose

### Requirements

- Docker with Compose v2
- Linux, or Windows with WSL2 (WSLg is needed for the GUI window)

### Run

```bash
docker compose up --build
```

Factory models are saved in `./data`.

To run only the backend and start the GUI outside Docker (see option 2, step 5):

```bash
docker compose up --build kafka persistence simulation
```

### Stop

```bash
docker compose down
```

## Option 2: Without Docker

### Requirements

- JDK 17
- Maven 3.9
- Kafka 3.x ([download](https://kafka.apache.org/downloads))

### Build

From the repository root:

```bash
mvn -f fr.tp.slr201.projects.robotsim.service.simulation/pom.xml -DskipTests package

CP="libs/*:libs/jgrapht/lib/*:libs/jackson/*:libs/kafka/*"
find src -name '*.java' ! -name TestRobotSimSerializationJSON.java > sources.txt
javac -d bin -cp "$CP" @sources.txt
```

On Windows, use `;` instead of `:` in every classpath (`CP` above and the `-cp` arguments in steps 3 and 5).

### Run

Start each step in its own terminal, in this order.

1. Zookeeper, from the Kafka folder:
   ```bash
   bin/zookeeper-server-start.sh config/zookeeper.properties
   ```
2. Kafka, from the Kafka folder:
   ```bash
   bin/kafka-server-start.sh config/server.properties
   ```
3. Persistence server, from the repository root:
   ```bash
   mkdir -p data && cd data
   java -cp "../bin:../libs/*:../libs/jgrapht/lib/*:../libs/jackson/*:../libs/kafka/*" fr.tp.inf112.projects.robotsim.app.FactoryPersistenceServer
   ```
4. Simulation service, from the repository root:
   ```bash
   java -jar fr.tp.slr201.projects.robotsim.service.simulation/target/fr.tp.slr201.projects.robotsim.service.simulation-0.0.1-SNAPSHOT.jar
   ```
5. GUI, from the repository root:
   ```bash
   java -Djava.util.logging.config.file=config/logging.properties -cp "bin:libs/*:libs/jgrapht/lib/*:libs/jackson/*:libs/kafka/*" fr.tp.inf112.projects.robotsim.app.SimulatorApplication
   ```

To use Eclipse, import the project, add the jars from `libs/` to the build path, and run it.

## Use

- **Animation > Start Animation** simulates the model on screen. It is saved on the persistence server as `default.factory` when the GUI starts.
- The robots start moving about 3 seconds after Start, the time Kafka takes to connect the GUI.
- **File > Save Canvas** saves a model and **File > Open Canvas** loads one. Models are stored on the persistence server.
- **Animation > Stop Animation** stops the simulation.

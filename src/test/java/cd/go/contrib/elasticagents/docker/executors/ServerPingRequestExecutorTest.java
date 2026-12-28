/*
 * Copyright 2022 Thoughtworks, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package cd.go.contrib.elasticagents.docker.executors;

import cd.go.contrib.elasticagents.docker.*;
import cd.go.contrib.elasticagents.docker.requests.ServerPingRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

public class ServerPingRequestExecutorTest {
    private final PluginRequest pluginRequest = mock(PluginRequest.class);
    private final Map<String, DockerContainers> clusters = new LinkedHashMap<>();
    private ServerPingRequest serverPingRequest;

    @BeforeEach
    public void setUp() {
        serverPingRequest = new ServerPingRequest(List.of(
                Map.of("docker_uri", "tcp://first:2376"),
                Map.of("docker_uri", "tcp://second:2376"),
                Map.of("docker_uri", "tcp://third:2376")));
        for (ClusterProfileProperties cluster : serverPingRequest.allClusterProfileProperties()) {
            DockerContainers dockerContainers = mock(DockerContainers.class);
            when(dockerContainers.instancesCreatedAfterTimeout(any(), any())).thenReturn(new Agents());
            clusters.put(cluster.uuid(), dockerContainers);
        }
    }

    @Test
    public void shouldNotRemoveAgentsThatBelongToAnyCluster() throws Exception {
        int i = 0;
        Agents agents = new Agents();
        for (DockerContainers dockerContainers : clusters.values()) {
            Agent agent = building("agent-" + i++);
            agents.add(agent);
            when(dockerContainers.hasInstance(agent.elasticAgentId())).thenReturn(true);
        }
        when(pluginRequest.listAgents()).thenReturn(agents);

        new ServerPingRequestExecutor(serverPingRequest, clusters, pluginRequest).execute();

        verify(pluginRequest, never()).disableAgents(argThat(toDisable -> !toDisable.isEmpty()));
        verify(pluginRequest, never()).deleteAgents(argThat(toDelete -> !toDelete.isEmpty()));
    }

    @Test
    public void shouldRemoveAgentsThatDoNotBelongToAnyCluster() throws Exception {
        Agent missing = building("missing");
        when(pluginRequest.listAgents()).thenReturn(new Agents(List.of(missing)));

        new ServerPingRequestExecutor(serverPingRequest, clusters, pluginRequest).execute();

        verify(pluginRequest).disableAgents(List.of(missing));
        verify(pluginRequest).deleteAgents(List.of(missing));
    }

    private Agent building(String id) {
        return new Agent(id, Agent.AgentState.Building, Agent.BuildState.Building, Agent.ConfigState.Enabled);
    }
}

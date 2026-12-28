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

package cd.go.contrib.elasticagents.docker;

import com.spotify.docker.client.DockerClient;
import com.spotify.docker.client.messages.Container;
import com.thoughtworks.go.plugin.api.GoApplicationAccessor;
import com.thoughtworks.go.plugin.api.request.DefaultGoPluginApiRequest;
import com.thoughtworks.go.plugin.api.response.DefaultGoApiResponse;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class DockerPluginIntegrationTest extends BaseIntegrationTest {

    @Test
    public void shouldShareInstancesBetweenConcurrentFirstRequestsForACluster() throws Exception {
        docker.pull("alpine:latest");
        GoApplicationAccessor accessor = mock(GoApplicationAccessor.class);
        when(accessor.submit(any())).thenReturn(DefaultGoApiResponse.success("[]"));
        DockerPlugin plugin = new DockerPlugin();
        plugin.initializeGoApplicationAccessor(accessor);

        String pipeline = "race-" + UUID.randomUUID();
        int requests = 5;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        List<Future<?>> results = new ArrayList<>();
        try {
            for (int i = 0; i < requests; i++) {
                DefaultGoPluginApiRequest request = new DefaultGoPluginApiRequest(Constants.EXTENSION_TYPE, Constants.EXTENSION_API_VERSION, "cd.go.elastic-agent.create-agent");
                request.setRequestBody(createAgentJson(pipeline, i));
                results.add(pool.submit(() -> {
                    start.await();
                    return plugin.handle(request);
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get();
            }
        } finally {
            pool.shutdown();
            int created = 0;
            for (Container container : docker.listContainers(DockerClient.ListContainersParam.allContainers(), DockerClient.ListContainersParam.withLabel(Constants.CREATED_BY_LABEL_KEY, Constants.PLUGIN_ID))) {
                if (container.labels().get(Constants.JOB_IDENTIFIER_LABEL_KEY).contains(pipeline)) {
                    containers.add(container.id());
                    created++;
                }
            }
            assertEquals(1, created, "max_docker_containers is 1");
        }
    }

    private String createAgentJson(String pipeline, int i) {
        return String.format("{\"auto_register_key\":\"key\",\"environment\":\"prod\","
                + "\"elastic_agent_profile_properties\":{\"Image\":\"alpine:latest\",\"Command\":\"/bin/sleep\\n60\"},"
                + "\"cluster_profile_properties\":{\"go_server_url\":\"http://localhost/go\",\"max_docker_containers\":\"1\",\"docker_uri\":\"%s\"},"
                + "\"job_identifier\":{\"pipeline_name\":\"%s\",\"pipeline_counter\":1,\"pipeline_label\":\"1\",\"stage_name\":\"s\",\"stage_counter\":\"1\",\"job_name\":\"j%d\",\"job_id\":%d}}",
                builder.uri(), pipeline, i, i);
    }
}

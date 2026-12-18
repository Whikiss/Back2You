package cn.edu.lostfound.media;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="back2you.workers.enabled",havingValue="true",matchIfMissing=true)
public class VisionWorker {
    private final VisionFeatureService vision;
    public VisionWorker(VisionFeatureService vision) { this.vision=vision; }

    @Scheduled(fixedDelayString="${back2you.vision.interval-ms:5000}",initialDelay=15000)
    public void run() { vision.processPending(2); }
}

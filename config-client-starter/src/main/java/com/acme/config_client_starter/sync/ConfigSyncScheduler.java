package com.acme.config_client_starter.sync;

import com.acme.config_client_starter.service.ConfigService;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.TriggerBuilder;
import org.quartz.impl.StdSchedulerFactory;
import org.springframework.context.SmartLifecycle;

import java.util.Properties;
import java.util.UUID;

/**
 * Agendador Quartz privado do SDK. Não expõe beans do Quartz, para não interferir em um
 * Quartz que a aplicação cliente já use.
 */
public class ConfigSyncScheduler implements SmartLifecycle {

    private static final String JOB_NAME = "configSyncJob";
    private static final String TRIGGER_NAME = "configSyncTrigger";
    private static final String SCHEDULER_PREFIX = "ConfigSyncScheduler-";
    private static final String THREAD_COUNT_PROPERTY = "org.quartz.threadPool.threadCount";
    private static final String THREAD_COUNT = "1";

    private final ConfigService configService;
    private final String cron;
    private volatile Scheduler scheduler;

    public ConfigSyncScheduler(ConfigService configService, String cron) {
        this.configService = configService;
        this.cron = cron;
    }

    @Override
    public void start() {
        Properties quartz = new Properties();
        quartz.setProperty(StdSchedulerFactory.PROP_SCHED_INSTANCE_NAME, SCHEDULER_PREFIX + UUID.randomUUID());
        quartz.setProperty(THREAD_COUNT_PROPERTY, THREAD_COUNT);
        try {
            Scheduler created = new StdSchedulerFactory(quartz).getScheduler();
            created.setJobFactory((bundle, owner) -> new ConfigSyncJob(configService));
            created.scheduleJob(
                    JobBuilder.newJob(ConfigSyncJob.class).withIdentity(JOB_NAME).build(),
                    TriggerBuilder.newTrigger()
                            .withIdentity(TRIGGER_NAME)
                            .withSchedule(CronScheduleBuilder.cronSchedule(cron))
                            .build());
            created.start();
            scheduler = created;
        } catch (SchedulerException e) {
            throw new IllegalStateException("Não foi possível iniciar a sincronização periódica", e);
        }
    }

    @Override
    public void stop() {
        if (scheduler == null) {
            return;
        }
        try {
            scheduler.shutdown();
        } catch (SchedulerException e) {
            throw new IllegalStateException("Erro ao parar a sincronização periódica", e);
        } finally {
            scheduler = null;
        }
    }

    @Override
    public boolean isRunning() {
        return scheduler != null;
    }
}

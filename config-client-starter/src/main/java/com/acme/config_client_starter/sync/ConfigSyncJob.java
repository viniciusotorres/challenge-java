package com.acme.config_client_starter.sync;

import com.acme.config_client_starter.service.ConfigService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobExecutionContext;

/** Job do Quartz. Recebe o serviço pelo construtor, através da JobFactory do agendador. */
@DisallowConcurrentExecution
public class ConfigSyncJob implements Job {

    private final ConfigService configService;

    public ConfigSyncJob(ConfigService configService) {
        this.configService = configService;
    }

    @Override
    public void execute(JobExecutionContext context) {
        configService.syncAll();
    }
}

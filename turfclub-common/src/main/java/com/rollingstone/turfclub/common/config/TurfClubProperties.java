package com.rollingstone.turfclub.common.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings shared by every Turf Club service.
 *
 * <pre>
 * turfclub:
 *   brand: Rollingstone Turf Club
 *   module:
 *     code: CORE                 # role prefix -> CORE_VIEW / CORE_MANAGE, reference-data module code
 *     name: Enterprise Core
 *     icon: bi-building
 *   portal-url: http://localhost:8101
 *   modules:                     # navigation menu (defaults in turfclub-defaults.properties)
 *     - code: CORE
 *       name: Enterprise Core
 *       url: http://localhost:8101
 *       icon: bi-building
 *       stage: 1
 * </pre>
 */
@ConfigurationProperties(prefix = "turfclub")
public class TurfClubProperties {

    private String brand = "Rollingstone Turf Club";
    private String portalUrl = "http://localhost:8101";
    private final Module module = new Module();
    private List<Module> modules = new ArrayList<>();
    /** Maximum rows written to an Excel export (protects the JVM heap). */
    private int exportMaxRows = 50000;
    /** Highest delivered build stage; modules of later stages are shown as "coming soon". */
    private int deployedStage = 1;
    private final Outbox outbox = new Outbox();
    /** Legal entity used when a module event has no entity of its own (horse registration, licences). */
    private String defaultEntityCode = "RSTC";
    /** Root folder for uploaded documents; each module writes below its own sub-folder. */
    private String storageRoot = System.getProperty("user.home") + "/turfclub-data/uploads";

    public String getDefaultEntityCode() {
        return defaultEntityCode;
    }

    public void setDefaultEntityCode(String defaultEntityCode) {
        this.defaultEntityCode = defaultEntityCode;
    }

    public String getStorageRoot() {
        return storageRoot;
    }

    public void setStorageRoot(String storageRoot) {
        this.storageRoot = storageRoot;
    }

    public Outbox getOutbox() {
        return outbox;
    }

    /**
     * Accounting-event outbox relay (integration.accounting_event_outbox -> GL API).
     * Enable in every service that publishes accounting events; needs the "svc" client-credentials registration.
     */
    public static class Outbox {
        private boolean relayEnabled = false;
        private String glUrl = "http://localhost:8102";
        private int batchSize = 20;
        private int maxAttempts = 8;

        public boolean isRelayEnabled() {
            return relayEnabled;
        }

        public void setRelayEnabled(boolean relayEnabled) {
            this.relayEnabled = relayEnabled;
        }

        public String getGlUrl() {
            return glUrl;
        }

        public void setGlUrl(String glUrl) {
            this.glUrl = glUrl;
        }

        public int getBatchSize() {
            return batchSize;
        }

        public void setBatchSize(int batchSize) {
            this.batchSize = batchSize;
        }

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }
    }

    public int getDeployedStage() {
        return deployedStage;
    }

    public void setDeployedStage(int deployedStage) {
        this.deployedStage = deployedStage;
    }

    public boolean isAvailable(Module candidate) {
        return candidate != null && candidate.getStage() <= deployedStage;
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public String getPortalUrl() {
        return portalUrl;
    }

    public void setPortalUrl(String portalUrl) {
        this.portalUrl = portalUrl;
    }

    public Module getModule() {
        return module;
    }

    public List<Module> getModules() {
        return modules;
    }

    public void setModules(List<Module> modules) {
        this.modules = modules;
    }

    public int getExportMaxRows() {
        return exportMaxRows;
    }

    public void setExportMaxRows(int exportMaxRows) {
        this.exportMaxRows = exportMaxRows;
    }

    /** Role required for read access to this module, e.g. CORE_VIEW. */
    public String viewRole() {
        return module.getCode() + "_VIEW";
    }

    /** Role required for create/update access to this module, e.g. CORE_MANAGE. */
    public String manageRole() {
        return module.getCode() + "_MANAGE";
    }

    public static class Module {
        private String code = "CORE";
        private String name = "Enterprise Core";
        private String url;
        private String icon = "bi-grid";
        private String description;
        private int stage = 1;

        public String getCode() {
            return code;
        }

        public void setCode(String code) {
            this.code = code;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getIcon() {
            return icon;
        }

        public void setIcon(String icon) {
            this.icon = icon;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public int getStage() {
            return stage;
        }

        public void setStage(int stage) {
            this.stage = stage;
        }
    }
}

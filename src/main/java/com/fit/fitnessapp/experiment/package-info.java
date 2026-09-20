@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"auth::current-user", "auth::personal-read", "api::lifecycle", "api::evidence-source"})
package com.fit.fitnessapp.experiment;

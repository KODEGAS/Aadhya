package com.adhya.clinical;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test")
class TestDependencyProbe implements DependencyProbe {
    @Override
    public boolean up(String service) { return true; }
}

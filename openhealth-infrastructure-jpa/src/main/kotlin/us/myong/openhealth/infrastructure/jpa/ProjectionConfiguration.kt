package us.myong.openhealth.infrastructure.jpa

import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.context.annotation.Configuration

@Configuration
@EntityScan(basePackageClasses = [ChartRow::class])
class ProjectionConfiguration

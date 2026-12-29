package us.myong.openhealth.api.imaging.application

import com.github.f4b6a3.ulid.UlidCreator

@JvmInline value class ReportId(val value: String = UlidCreator.getUlid().toString())

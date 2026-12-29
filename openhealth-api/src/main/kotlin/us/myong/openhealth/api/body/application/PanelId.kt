package us.myong.openhealth.api.body.application

import com.github.f4b6a3.ulid.UlidCreator

@JvmInline value class PanelId(val value: String = UlidCreator.getUlid().toString())

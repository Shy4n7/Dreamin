p='app/build.gradle.kts'; s=open(p).read()
if 'robolectric' not in s:
    s=s.replace('unitTests.isReturnDefaultValues = true','unitTests.isReturnDefaultValues = true\n        unitTests.isIncludeAndroidResources = true\n        unitTests.all { it.systemProperty("robolectric.pixelCopyRenderMode", "hardware"); it.maxHeapSize = "3g"; it.testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }')
    s=s.replace('    testImplementation("junit:junit:4.13.2")','    testImplementation("junit:junit:4.13.2")\n    testImplementation("org.robolectric:robolectric:4.14.1")\n    testImplementation("androidx.compose.ui:ui-test-junit4")')
    open(p,'w').write(s)

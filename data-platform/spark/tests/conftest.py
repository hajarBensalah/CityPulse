def pytest_configure(config):
    config.addinivalue_line("markers", "db: marks tests that require a running database")
    config.addinivalue_line("markers", "sedona: marks tests that require Sedona JARs")

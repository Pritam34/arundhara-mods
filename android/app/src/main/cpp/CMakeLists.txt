cmake_minimum_required(VERSION 3.22.1)
project("arundhara_native")

add_library(arundhara_native SHARED
    native-checks.cpp
)

find_library(log-lib log)
target_link_libraries(arundhara_native ${log-lib})

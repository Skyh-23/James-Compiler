cmake_minimum_required(VERSION 3.22)
project(JamesDemo LANGUAGES C CXX)
add_library(james_demo SHARED counter.c bridge.cpp)
target_compile_features(james_demo PRIVATE c_std_11 cxx_std_17)

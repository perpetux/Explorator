# chiave.c lo scrive .github/scripts/chiave.py durante la build.
cmake_minimum_required(VERSION 3.10)
project(chiave C)
add_library(chiave SHARED chiave.c)
target_link_options(chiave PRIVATE "-Wl,-z,max-page-size=16384")
